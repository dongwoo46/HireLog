package com.hirelog.api.job.application.crawl

import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.crawl.port.CrawlCandidateCommand
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * 크롤링 후보 투입 스케줄러
 *
 * 책임:
 * - PENDING 후보를 배치 한도만큼 intake 로 투입
 *
 * 정책:
 * - 멀티 인스턴스: 후보별 FOR UPDATE SKIP LOCKED 로 중복 투입 방지 (분산 락 불필요)
 * - 배치 한도: 인스턴스·주기당 상한이다 (인스턴스 수만큼 배수로 늘어난다)
 */
@Component
class CrawlCandidateSubmitScheduler(
    private val crawlCandidateCommand: CrawlCandidateCommand,
    private val submitService: CrawlCandidateSubmitService
) {

    companion object {
        private const val BATCH_SIZE = 20
    }

    @Scheduled(cron = "0 */10 * * * *")
    fun submitPending() {
        val ids = crawlCandidateCommand.findPendingIds(BATCH_SIZE)
        if (ids.isEmpty()) {
            log.debug("[CRAWL_CANDIDATE_SUBMIT_SKIP] no pending candidate")
            return
        }

        var submitted = 0
        var failed = 0

        ids.forEach { id ->
            try {
                if (submitService.submit(id)) submitted++
            } catch (e: Exception) {
                failed++
                recordFailureSafely(id, e)
            }
        }

        log.info(
            "[CRAWL_CANDIDATE_SUBMIT_COMPLETE] pending={}, submitted={}, failed={}",
            ids.size, submitted, failed
        )
    }

    /**
     * 실패 기록 자체가 실패해도 남은 후보 처리를 멈추지 않는다
     */
    private fun recordFailureSafely(id: Long, cause: Exception) {
        try {
            submitService.recordFailure(id, cause.message)
        } catch (e: Exception) {
            log.error(
                "[CRAWL_CANDIDATE_RECORD_FAILURE_FAILED] id={}, cause={}, error={}",
                id, cause.message, e.message, e
            )
        }
    }
}
