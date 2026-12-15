package com.hirelog.api.job.domain.type

/**
 * 크롤링 후보 URL 처리 상태
 *
 * PENDING   : 투입 대기
 * SUBMITTED : intake 투입 완료 (이후 재투입 없음)
 * DUPLICATE : 이미 요약된 URL
 * FAILED    : 투입 시도 상한 초과
 */
enum class CrawlCandidateStatus {
    PENDING,
    SUBMITTED,
    DUPLICATE,
    FAILED
}
