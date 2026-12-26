package com.hirelog.api.job.domain.type

/**
 * 크롤링 후보 URL 처리 상태 (DB 제약 ck_crawl_candidate_status 와 같은 목록)
 *
 * PENDING   : 저장 대기
 * SUBMITTED : 공고로 저장 완료 (이후 재저장 없음)
 * DUPLICATE : 이미 저장된 공고
 * FAILED    : 저장 시도 상한 초과
 * BASELINE  : 목록 첫 수집 때 이미 있던 공고
 * EXCLUDED  : 1차 필터 제외
 */
enum class CrawlCandidateStatus {
    PENDING,
    SUBMITTED,
    DUPLICATE,
    FAILED,
    BASELINE,
    EXCLUDED
}
