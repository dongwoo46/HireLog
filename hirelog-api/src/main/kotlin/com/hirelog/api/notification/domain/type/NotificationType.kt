package com.hirelog.api.notification.domain.type

enum class NotificationType {

    // JobSummary
    JOB_SUMMARY_COMPLETED,
    JOB_SUMMARY_FAILED,
    JOB_SUMMARY_DUPLICATE,

    // UserRequest
    USER_REQUEST_REPLIED,

    // 관리자용 장애 알림
    SYSTEM_INCIDENT,

    // 관리자용 수집 성공 알림
    CRAWL_SUCCEEDED,

    // 회원이 누른 추천 계산이 끝남
    RECOMMEND_COMPUTED,
}
