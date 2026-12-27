# src/main_kafka.py

"""
Kafka 기반 Preprocess Pipeline Entry Point

프로세스 배치 전략 (2-core 최적화):
- OCR Process : CPU-bound (PaddleOCR) → 독립 프로세스, 1 core 점유
- TEXT Process : CPU-bound (정규식/문자열) → 독립 프로세스, 1 core 점유
  └─ URL Thread : I/O-bound (HTTP fetch) → TEXT 프로세스 내 스레드 (GIL 해제)

실패 처리:
- 처리 실패 → fail 토픽 발행
- fail 토픽 발행 실패 → 로컬 파일 백업
- 무조건 commit (파이프라인 멈추지 않음)

Graceful Shutdown:
- SIGTERM/SIGINT → multiprocessing.Event 설정
- 각 Worker 프로세스/스레드는 Event를 감지하고 현재 메시지 완료 후 종료
"""

import logging
import multiprocessing
import os
import signal
import threading
import time
import uuid
from dataclasses import dataclass
from multiprocessing.synchronize import Event

from infra.config.kafka_config import (
    load_kafka_config,
    load_kafka_worker_config,
    KafkaConfig,
    WorkerConfig,
)

# ==================================================
# Logging 설정 (메인 프로세스 전용, spawn re-import 방지)
# ==================================================
from utils.logger import setup_logging

if __name__ == "__main__" or multiprocessing.current_process().name == "MainProcess":
    setup_logging("DEBUG")

logger = logging.getLogger(__name__)


def _init_process_logging():
    """자식 프로세스 logging 초기화 (spawn 시 부모 설정 미상속)

    NOTE: 반드시 PaddleOCR 등 외부 라이브러리 import 이후에 호출해야 한다.
    ppocr은 import 시 자체 handler를 root logger에 등록하는데,
    setup_logging이 먼저 실행되면 ppocr import가 JSON handler를 덮어쓴다.
    """
    import sys

    if hasattr(sys.stderr, "reconfigure"):
        sys.stderr.reconfigure(line_buffering=True)
    setup_logging("DEBUG")


def _close_producers(producers: list, log: logging.Logger) -> None:
    """종료 정리. 하나가 실패해도 나머지를 닫음"""
    for producer in producers:
        try:
            producer.close()
        except Exception:
            log.warning("Producer close failed", exc_info=True)


@dataclass(frozen=True)
class _WorkerSetup:
    """워커 프로세스에 넘기는 설정. spawn 이라 pickle 되는 값만"""

    kafka: KafkaConfig
    worker: WorkerConfig
    instance_id: str
    ocr_grpc_port: int


def _create_worker(worker_cls, topic, client_id, setup, shutdown_event):
    """Consumer/Producer/Worker 인스턴스 생성 (프로세스 내부 호출 전용)"""
    from infra.kafka.kafka_client_factory import KafkaClientFactory
    from infra.kafka.kafka_consumer import KafkaStreamConsumer
    from infra.kafka.kafka_producer import KafkaStreamProducer

    factory = KafkaClientFactory(setup.kafka.connection)
    raw_consumer = factory.create_consumer(
        group_id=setup.kafka.consumer_group,
        client_id=client_id,
    )
    consumer = KafkaStreamConsumer(
        consumer=raw_consumer,
        topic=topic,
        poll_timeout_sec=setup.kafka.poll_timeout_sec,
    )

    raw_producer = factory.create_producer(
        client_id=f"{client_id}-producer",
    )
    producer = KafkaStreamProducer(raw_producer)

    worker = worker_cls(
        consumer=consumer,
        producer=producer,
        result_topic=setup.kafka.result_topic,
        fail_topic=setup.kafka.fail_topic,
        config=setup.worker,
        shutdown_event=shutdown_event,
    )
    return worker, producer


def _restore_logging() -> None:
    """ppocr 이 import 와 모델 로드 때 바꾼 root logger 를 되돌림"""
    setup_logging("DEBUG")
    logging.disable(logging.NOTSET)


def _warm_up_ocr(log: logging.Logger) -> None:
    """
    모델 로드를 worker.run() 전에 끝냄

    PaddleOCR 은 첫 .ocr() 호출 때 모델을 읽으면서 logging.disable() 을 부름
    → 빈 이미지로 미리 부르고 logging 을 되돌려야 실행 중 로그가 남음
    """
    log.info("Warming up PaddleOCR model", extra={"proc": "ocr"})
    try:
        import numpy as np
        from ocr.engine import _ocr as _paddle_ocr

        _paddle_ocr.ocr(np.zeros((64, 64, 3), dtype=np.uint8))
    except Exception:
        # 첫 요청 때 모델을 다시 읽으므로 계속 진행
        log.warning("PaddleOCR warmup failed", exc_info=True)
    _restore_logging()


def _run_ocr_process(shutdown_event: Event, setup: _WorkerSetup) -> None:
    """
    OCR 전용 프로세스 (CPU-bound)

    PaddleOCR 모델이 CPU를 집중 사용하므로 독립 프로세스로 격리
    """
    # 미설정 시 코어 수만큼 스레드를 만들어 다른 프로세스의 core 를 침범. PaddleOCR import 전에 설정
    for name in ("OMP_NUM_THREADS", "OPENBLAS_NUM_THREADS", "MKL_NUM_THREADS"):
        os.environ[name] = "1"

    # startup 로그를 보이게 하려고 import 전에 logging 먼저 설정
    _init_process_logging()
    client_id = f"ocr-consumer-{setup.instance_id}"
    log = logging.getLogger(f"process.ocr.{client_id}")
    log.info("Loading OCR engine (PaddleOCR model init)", extra={"proc": "ocr"})

    from worker.ocr_kafka_worker import OcrKafkaWorker

    _restore_logging()
    _warm_up_ocr(log)
    log.info("OCR engine ready", extra={"proc": "ocr"})

    from ocr.grpc.ocr_server import OcrGrpcServer

    grpc_server = OcrGrpcServer(port=setup.ocr_grpc_port)
    grpc_server.start()

    # 워커를 만들다 실패해도 정리 코드가 원래 오류를 가리지 않게 목록으로 모음
    producers = []
    try:
        worker, producer = _create_worker(
            OcrKafkaWorker, setup.kafka.ocr_topic, client_id, setup, shutdown_event
        )
        producers.append(producer)
        worker.run()
    except KeyboardInterrupt:
        log.warning("Process interrupted", exc_info=True, extra={"proc": "ocr"})
    except Exception:
        log.exception("Process crashed", extra={"proc": "ocr"})
        raise
    finally:
        grpc_server.stop()
        _close_producers(producers, log)
        log.info("Process exiting", extra={"proc": "ocr"})


def _run_text_url_process(shutdown_event: Event, setup: _WorkerSetup) -> None:
    """
    TEXT + URL 혼합 프로세스

    - TEXT Worker: 메인 스레드 (CPU-bound)
    - URL Worker:  별도 스레드 (I/O-bound, HTTP 대기 중 GIL 해제)
    """
    _init_process_logging()
    log = logging.getLogger("process.text_url")
    producers = []
    try:
        _run_text_and_url(shutdown_event, setup, producers, log)
    except KeyboardInterrupt:
        log.warning("Process interrupted", exc_info=True, extra={"proc": "text_url"})
    except Exception:
        log.exception("Process crashed", extra={"proc": "text_url"})
        raise
    finally:
        _close_producers(producers, log)
        log.info("Process exiting", extra={"proc": "text_url"})


def _run_text_and_url(
    shutdown_event: Event, setup: _WorkerSetup, producers: list, log: logging.Logger
) -> None:
    """만든 producer 는 바로 producers 에 넣음. 뒤에서 실패해도 부른 쪽이 닫음"""
    from worker.text_kafka_worker import TextKafkaWorker
    from worker.url_kafka_worker import UrlKafkaWorker

    url_worker, url_producer = _create_worker(
        UrlKafkaWorker,
        setup.kafka.url_topic,
        f"url-consumer-{setup.instance_id}",
        setup,
        shutdown_event,
    )
    producers.append(url_producer)
    url_thread = threading.Thread(
        target=url_worker.run, name="url-worker-thread", daemon=True
    )
    url_thread.start()
    log.info("URL worker thread started")

    text_worker, text_producer = _create_worker(
        TextKafkaWorker,
        setup.kafka.text_topic,
        f"text-consumer-{setup.instance_id}",
        setup,
        shutdown_event,
    )
    producers.append(text_producer)
    text_worker.run()

    # TEXT 종료 후 URL 스레드 대기
    url_thread.join(timeout=setup.worker.shutdown_timeout_sec)


def _run_embedding_server() -> None:
    """
    임베딩 서버 프로세스

    FastAPI + uvicorn (I/O-bound)
    Spring에서 HTTP로 호출 → 벡터 반환
    """
    _init_process_logging()
    log = logging.getLogger("process.embedding")
    log.info("Starting embedding server")

    import uvicorn
    from embedding.model import load_model

    host = os.environ.get("EMBEDDING_SERVER_HOST", "0.0.0.0")
    port = int(os.environ.get("EMBEDDING_SERVER_PORT", "8000"))

    load_model()

    uvicorn.run(
        "embedding.main:app",
        host=host,
        port=port,
        log_config=None,
    )


def _is_enabled(name: str) -> bool:
    """스케줄러 사용 여부. 기본은 꺼짐. 배포만으로 시작되지 않게 함"""
    return os.environ.get(name, "").strip().lower() == "true"


def _run_crawl_scheduler_process(shutdown_event: Event) -> None:
    """원티드 수집 스케줄러 프로세스 (매시 정각 KST)"""
    _init_process_logging()
    from crawl.scheduler import run_scheduler_process

    run_scheduler_process(shutdown_event)


def _run_recommend_scheduler_process(shutdown_event: Event) -> None:
    """추천 계산 스케줄러 프로세스 (매시 40분 KST)"""
    _init_process_logging()
    from recommend.scheduler import run_scheduler_process

    run_scheduler_process(shutdown_event)


# 켜는 환경변수, 프로세스 이름, 진입점
_SCHEDULERS = (
    ("CRAWL_SCHEDULE_ENABLED", "crawl-scheduler-process", _run_crawl_scheduler_process),
    (
        "RECOMMEND_SCHEDULE_ENABLED",
        "recommend-scheduler-process",
        _run_recommend_scheduler_process,
    ),
)


def _enabled_schedulers(
    shutdown_event: Event,
) -> list[multiprocessing.Process]:
    processes = []
    for variable, name, target in _SCHEDULERS:
        if _is_enabled(variable):
            processes.append(
                multiprocessing.Process(
                    target=target, args=(shutdown_event,), name=name, daemon=False
                )
            )
        else:
            logger.info(
                "Scheduler disabled", extra={"scheduler": name, "variable": variable}
            )
    return processes


def _load_setup() -> _WorkerSetup:
    kafka_config = load_kafka_config()
    logger.info(
        "Config loaded",
        extra={
            "bootstrap_servers": kafka_config.bootstrap_servers,
            "text_topic": kafka_config.text_topic,
            "ocr_topic": kafka_config.ocr_topic,
            "url_topic": kafka_config.url_topic,
            "result_topic": kafka_config.result_topic,
            "fail_topic": kafka_config.fail_topic,
            "consumer_group": kafka_config.consumer_group,
        },
    )
    setup = _WorkerSetup(
        kafka=kafka_config,
        worker=load_kafka_worker_config(),
        instance_id=uuid.uuid4().hex[:8],
        ocr_grpc_port=int(os.environ.get("OCR_GRPC_PORT", "50051")),
    )
    logger.info("Instance created", extra={"instance_id": setup.instance_id})
    return setup


def _worker_processes(
    shutdown_event: Event, setup: _WorkerSetup
) -> list[multiprocessing.Process]:
    """
    프로세스 배치 (2-core 최적화)

    - OCR (CPU-bound, 1 core)
    - TEXT (CPU-bound, 메인 스레드) + URL (I/O-bound, 스레드)
    - Embedding Server (I/O-bound, FastAPI)
    """
    return [
        multiprocessing.Process(
            target=_run_ocr_process,
            args=(shutdown_event, setup),
            name="ocr-process",
            daemon=False,
        ),
        multiprocessing.Process(
            target=_run_text_url_process,
            args=(shutdown_event, setup),
            name="text-url-process",
            daemon=False,
        ),
        multiprocessing.Process(
            target=_run_embedding_server, name="embedding-process", daemon=False
        ),
    ]


def _install_shutdown_handler(shutdown_event: Event) -> None:
    def shutdown_handler(signum, frame):
        sig_name = signal.Signals(signum).name
        logger.info("Shutdown signal received", extra={"signal": sig_name})
        shutdown_event.set()

    signal.signal(signal.SIGTERM, shutdown_handler)
    signal.signal(signal.SIGINT, shutdown_handler)


def _wait_until_stopped(
    processes: list[multiprocessing.Process], shutdown_event: Event
) -> None:
    """종료 신호가 오거나 워커가 모두 죽을 때까지 기다림"""
    try:
        while not shutdown_event.is_set():
            if not any(process.is_alive() for process in processes):
                logger.warning("All worker processes have stopped unexpectedly")
                break
            time.sleep(1)
    except KeyboardInterrupt:
        logger.info("KeyboardInterrupt received")
        shutdown_event.set()


def _join_or_terminate(process: multiprocessing.Process, timeout: float) -> None:
    process.join(timeout=timeout)
    if process.is_alive():
        logger.warning(
            "Process did not finish in time, terminating",
            extra={"process_name": process.name, "child_pid": process.pid},
        )
        process.terminate()
        process.join(timeout=5)
        return
    logger.info(
        "Process finished",
        extra={"process_name": process.name, "exit_code": process.exitcode},
    )


def main():
    """메인 진입점"""
    logger.info("Preprocess Pipeline starting")
    setup = _load_setup()
    shutdown_event = multiprocessing.Event()

    # 생존 감시 대상은 워커뿐. 스케줄러는 종료 신호 전까지 안 죽음
    # → 넣으면 워커가 모두 죽어도 메인이 모르고 컨테이너가 다시 뜨지 않음
    workers = _worker_processes(shutdown_event, setup)
    processes = workers + _enabled_schedulers(shutdown_event)
    _install_shutdown_handler(shutdown_event)

    for process in processes:
        process.start()
        logger.info(
            "Worker process started",
            extra={"process_name": process.name, "child_pid": process.pid},
        )
    logger.info("All worker processes running")

    _wait_until_stopped(workers, shutdown_event)

    logger.info("Waiting for worker processes to finish")
    for process in processes:
        _join_or_terminate(process, setup.worker.shutdown_timeout_sec)
    logger.info("Preprocess Pipeline stopped")


if __name__ == "__main__":
    multiprocessing.set_start_method("spawn", force=True)
    main()
