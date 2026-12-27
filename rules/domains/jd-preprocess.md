# 도메인: JD 전처리
<!-- devkit:pointer
path: ^(preprocess-pipeline|hirelog-web)/|^hirelog-api/src/main/kotlin/
why: 요청 필드, 플랫폼 분기, TEXT/OCR 규칙, 전처리 주의점
-->
<!-- devkit:scope repo-only -->

---

## 신규 기능 추가 시 수정 위치

### 요청 필드 추가
1. `hirelog-api`: 요청 DTO → JdPreprocessRequestMessage → JdIntakeService → Controller
2. `hirelog-web`: `types/jobSummary.ts` → 해당 서비스 → 페이지 UI
3. `preprocess-pipeline`: `inputs/jd_preprocess_input.py` → `parse_jd_preprocess_message.py`

### 전처리 및 섹션 분리 플랫폼별 분기 (URL only)
→ `preprocess-pipeline/src/url/section_strategies/` 에 파일 추가
→ `preprocessor.py`의 `get_platform_module()` 분기 추가
→ 각 플랫폼 모듈에 `get_ui_noise_patterns`, `remove_menu_fragments`, `extract_sections` 구현
→ TEXT/OCR은 platform 무관 (platform 필드 없음, URL 요청은 `JobPlatform.from_url(input.url)` 로 판정)
→ 상세: `.claude/features/preprocess-pipeline/platform-based-preprocessing.md`

## 코딩 규칙

### Spring Boot / Kotlin
- enum 추가 시 Python `domain/` 에도 동일하게 추가
- Kafka 메시지 필드 추가 시 Python parse 로직도 함께 수정

### Python preprocess-pipeline
- 플랫폼 전용 로직은 `url/section_strategies/{platform}.py`에 격리
- `preprocessor.py`에 플랫폼 전용 코드 직접 작성 금지
- TEXT/OCR 파이프라인은 platform 필드를 사용하지 않음

## OCR 프로세스 로깅 초기화 순서

`main_kafka.py` `_run_ocr_process()`에서 아래 순서를 지킨다. ppocr 이 `logging.disable()` 을 호출해 로그가 끊긴 적이 있음(2026-04-07).

1. import 전 1차 `setup_logging()` 호출 (startup 로그용)
2. import 후 2차 `setup_logging()` + `logging.disable(logging.NOTSET)` 호출 (ppocr import 개입 override)
3. 워밍업 더미 추론(`np.zeros(64,64,3)`)으로 모델 로드를 worker.run() 전에 완료
4. 워밍업 후 3차 `setup_logging()` + `logging.disable(logging.NOTSET)` 재적용

## 전처리 주의점

4. **validate Rule 1**: coverage < 40% 섹션은 intro로 흡수됨 → 의도치 않은 섹션 손실 주의
- 헤더 문자열만으로 zone 판별. 내용(lines, lists) 절대 참조 안 함.
- OCR 결과는 신뢰하지 않는다
- 단계별 책임을 명확히 분리한다
