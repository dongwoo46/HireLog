package com.hirelog.api.job.domain.type

/** 회사가 하고 있는 개발 방식과 다루는 규모. 이름이 DB 에 저장되므로 바꾸지 않음 */
enum class TechPractice {
    MSA,
    LARGE_TRAFFIC,
    MESSAGE_QUEUE,
    CONTAINER_ORCHESTRATION,
    REALTIME,
    DISTRIBUTED_STORAGE,
    CI_CD,
    OBSERVABILITY,
    TEST_AND_REVIEW,
    DATA_PIPELINE,
}
