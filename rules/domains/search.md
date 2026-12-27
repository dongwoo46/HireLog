# 도메인: 검색과 임베딩
<!-- devkit:pointer
path: ^(hirelog-api/src/main|preprocess-pipeline/src)/.*(opensearch|embedding|rag)
why: knn_vector 매핑 변경, 임베딩 모델 일치
-->
<!-- devkit:scope repo-only -->

- `knn_vector` 필드는 생성 후 수정 불가 → 매핑 변경 시 반드시 `reindexAll` 호출
- 문서 저장 모델 = 쿼리 임베딩 모델 (반드시 동일)
