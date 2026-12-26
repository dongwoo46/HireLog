package com.hirelog.api.job.application.crawl

import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.crawl.port.CrawlCandidateCommand
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * 수집한 공고 저장 스케줄러
 *
 * 책임:
 * - 상세 원본이 채워진 PENDING 후보를 배치 한도만큼 공고로 저장
 *
 * 정책:
 * - 멀티 인스턴스: 후보별 FOR UPDATE SKIP LOCKED 로 중복 저장 방지 (분산 락 불필요)
 * - 배치 한도: 인스턴스·주기당 상한 (인스턴스 수만큼 배수로 증가)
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
     *
     * 메시지에는 접속 정보나 SQL 이 실릴 수 있어 DB 와 장애 기록에는 예외 종류만 남김
     */
    private fun recordFailureSafely(id: Long, cause: Exception) {
        log.error("[CRAWL_CANDIDATE_SUBMIT_ERROR] id={}", id, cause)
        try {
            submitService.recordFailure(id, cause.javaClass.simpleName)
        } catch (e: Exception) {
            log.error(
                "[CRAWL_CANDIDATE_RECORD_FAILURE_FAILED] id={}, cause={}, error={}",
                id, cause.javaClass.simpleName, e.message, e
            )
        }
    }
}
