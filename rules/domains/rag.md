# 도메인: RAG
<!-- devkit:pointer
path: ^hirelog-api/src/main/kotlin/.*/rag/
why: LLM 에 넘기는 수치의 제한
-->
<!-- devkit:scope repo-only -->

- LLM에 raw 수치 전달 금지 — Executor가 계산 완료 후 `AggregationEntry`로만 전달 (hallucination 방지)
