package com.hirelog.api.job.application.crawl

import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.crawl.port.CrawlCandidateCommand
import com.hirelog.api.job.application.intake.JdIntakeService
import com.hirelog.api.job.application.intake.UrlIntakeResult
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * CrawlCandidate 투입 Service
 *
 * 트랜잭션 정책:
 * - 후보 1건 = 트랜잭션 1개 (행 잠금 + intake 투입 + 상태 전이를 함께 커밋)
 * - 투입 실패는 롤백 뒤 별도 트랜잭션으로 시도 횟수를 기록
 */
@Service
class CrawlCandidateSubmitService(
    private val crawlCandidateCommand: CrawlCandidateCommand,
    private val jdIntakeService: JdIntakeService
) {

    /**
     * @return 이 호출이 후보를 처리했으면 true, 다른 인스턴스가 잡았거나 PENDING 이 아니면 false
     */
    @Transactional
    fun submit(id: Long): Boolean {
        val candidate = crawlCandidateCommand.findPendingForSubmit(id) ?: return false

        val result = jdIntakeService.requestUrlWithoutMember(
            brandName = candidate.brandName,
            brandPositionName = candidate.positionName,
            url = candidate.url
        )

        when (result) {
            is UrlIntakeResult.Duplicate -> candidate.markDuplicate()
            is UrlIntakeResult.NewRequest -> candidate.markSubmitted()
        }
        crawlCandidateCommand.save(candidate)

        log.info(
            "[CRAWL_CANDIDATE_SUBMITTED] id={}, status={}, url={}",
            candidate.id, candidate.status, candidate.url
        )
        return true
    }

    /**
     * 투입 실패 기록
     *
     * 규칙:
     * - 잠금 조회로 PENDING 인 행에만 적용한다
     * - 다른 인스턴스가 이미 SUBMITTED 로 바꿨거나 잠그고 있으면 기록하지 않는다
     *   (잠금 없이 덮어쓰면 SUBMITTED 가 PENDING 으로 되돌아가 재투입된다)
     */
    @Transactional
    fun recordFailure(id: Long, message: String?) {
        val candidate = crawlCandidateCommand.findPendingForSubmit(id)
        if (candidate == null) {
            log.info("[CRAWL_CANDIDATE_FAILURE_SKIPPED] id={}, reason=not pending or locked", id)
            return
        }
        candidate.recordFailure(message)
        crawlCandidateCommand.save(candidate)

        log.warn(
            "[CRAWL_CANDIDATE_SUBMIT_FAILED] id={}, status={}, attemptCount={}, error={}",
            candidate.id, candidate.status, candidate.attemptCount, message
        )
    }
}
