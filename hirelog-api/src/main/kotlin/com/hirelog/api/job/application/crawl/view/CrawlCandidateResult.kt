package com.hirelog.api.job.application.crawl.view

import com.hirelog.api.job.domain.type.CrawlCandidateStatus

/**
 * 관리자에게 보이는 공고별 수집 결과
 *
 * 실패해도 다시 시도하는 공고는 상태가 PENDING·BASELINE 으로 남아 시도 횟수로 구분
 */
enum class CrawlCandidateResult {
    SAVED,
    FAILED,
    EXCLUDED,
    DUPLICATE,
    WAITING;

    companion object {
        fun of(status: CrawlCandidateStatus, attemptCount: Int): CrawlCandidateResult =
            when (status) {
                CrawlCandidateStatus.SUBMITTED -> SAVED
                CrawlCandidateStatus.EXCLUDED -> EXCLUDED
                CrawlCandidateStatus.DUPLICATE -> DUPLICATE
                CrawlCandidateStatus.FAILED -> FAILED
                CrawlCandidateStatus.PENDING, CrawlCandidateStatus.BASELINE ->
                    if (attemptCount > 0) FAILED else WAITING
            }
    }
}
