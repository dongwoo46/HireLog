package com.hirelog.api.recommend.domain

/** 관심 공고의 업무와 자격에 붙인 주제. 목록과 순서는 수집기 profile_file.py 의 TOPIC_CODES 와 같음 */
enum class CareerTopic {
    OWNERSHIP,
    STABILITY,
    USER_SERVICE,
    COLLABORATION,
    SCALE_CONCURRENCY,
    OPERATION,
    LEADERSHIP,
    CONSISTENCY,
    PERFORMANCE,
    CODE_QUALITY,
    IMPROVEMENT,
    TROUBLESHOOTING,
    LEARNING,
    CUSTOMER_FOCUS,
    DEPLOYMENT,
    DATA_ML,
    COMMON_PLATFORM,
    REALTIME,
}
