# src/preprocess/worker/kafka/kafka_jd_preprocess_url_worker.py

"""
URL JD 전처리 Worker

책임:
- URL Fetch + 전처리 파이프라인 실행
- 전처리 결과를 Kafka Event DTO로 변환

비책임:
- Kafka 메시지 소비
- Kafka 결과 발행
- commit / retry 판단
"""

import json
import logging

from inputs.kafka_jd_preprocess_input import KafkaJdPreprocessInput
from outputs.kafka_jd_preprocess_output import KafkaJdPreprocessOutput
from preprocess.worker.kafka.kafka_base_jd_preprocess_worker import KafkaBaseJdPreprocessWorker
from preprocess.worker.pipeline.url_pipeline import UrlPipeline
from common.exceptions import ProcessingError, ErrorCode

logger = logging.getLogger(__name__)

# Kafka 프로듀서 기본 한도 1,000,000바이트. 다른 필드 몫을 남겨 절반
MAX_CANONICAL_MAP_BYTES = 500_000


def _require_publishable(canonical_map: dict) -> None:
    # 프로듀서와 같은 직렬화로 잼. 한글은 1자 3바이트
    size = len(json.dumps(canonical_map, ensure_ascii=False).encode("utf-8"))
    if size > MAX_CANONICAL_MAP_BYTES:
        raise ProcessingError(
            error_code=ErrorCode.PIPELINE_URL_002,
            message=f"본문이 너무 큼: {size}바이트, 한도 {MAX_CANONICAL_MAP_BYTES}바이트",
        )


class KafkaJdPreprocessUrlWorker(KafkaBaseJdPreprocessWorker):
    """
    Kafka 기반 URL JD 전처리 Worker

    execute()에서 결과 DTO만 반환한다.
    Kafka 발행은 상위 BaseKafkaWorker에서 처리한다.
    """

    def __init__(self):
        super().__init__()
        self.pipeline = UrlPipeline()

    def execute(self, input: KafkaJdPreprocessInput) -> KafkaJdPreprocessOutput:
        """
        URL JD 전처리 실행

        Returns:
            KafkaJdPreprocessOutput: 전처리 결과 DTO

        Raises:
            ProcessingError: 전처리 실패 시
        """
        try:
            # ==================================================
            # 1. URL Pipeline 실행
            # ==================================================
            result = self.pipeline.process(input)

            canonical_map = result.get("canonical_map", {})
            _require_publishable(canonical_map)
            document_meta = result.get("document_meta")

            # ==================================================
            # 2. Recruitment Period 추출 (읽기 전용)
            # ==================================================
            period = (
                document_meta.recruitment_period
                if document_meta and document_meta.recruitment_period
                else None
            )

            # ==================================================
            # 3. Skills 추출 (읽기 전용)
            # ==================================================
            skill_set = (
                document_meta.skill_set
                if document_meta and document_meta.skill_set
                else None
            )

            # ==================================================
            # 4. Kafka Event DTO 생성
            # ==================================================
            output = KafkaJdPreprocessOutput.from_domain(
                request_id=input.request_id,
                brand_name=input.brand_name,
                position_name=input.position_name,
                source=input.source,
                canonical_map=canonical_map,
                recruitment_period_type=period.period_type if period else None,
                opened_date=self._normalize_date(period.open_date) if period else None,
                closed_date=self._normalize_date(period.close_date) if period else None,
                skills=skill_set.skills if skill_set else None,
                source_url=input.url,  # URL 소스는 source_url 포함
            )

            logger.debug(
                "URL pipeline completed",
                extra={
                    "request_id": input.request_id,
                    "section_count": len(canonical_map),
                    "has_period": period is not None,
                    "has_skills": skill_set is not None,
                },
            )

            return output

        except ProcessingError:
            raise
        except Exception as e:
            raise ProcessingError(
                error_code=ErrorCode.PIPELINE_URL_001,
                message=f"URL 전처리 실패: {str(e)}",
                cause=e,
            )
