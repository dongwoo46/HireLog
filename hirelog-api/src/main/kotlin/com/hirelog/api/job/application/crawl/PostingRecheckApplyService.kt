package com.hirelog.api.job.application.crawl

import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.crawl.port.CrawlCandidateCommand
import com.hirelog.api.job.application.snapshot.port.JobSnapshotCommand
import com.hirelog.api.job.application.summary.JobSummaryOutboxPublisher
import com.hirelog.api.job.application.summary.port.JobSummaryCommand
import com.hirelog.api.job.domain.model.JobSnapshot
import com.hirelog.api.job.domain.model.JobSummary
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

/**
 * 수집기가 다시 읽은 공고를 화면과 검색에 반영하는 Service
 *
 * 트랜잭션 정책:
 * - 공고 1건 = 트랜잭션 1개 (행 잠금 + 본문·마감 반영 + 색인 이벤트 + 요청 비움을 함께 커밋)
 * - 실패하면 요청이 남아 다음 주기에 다시 시도
 *
 * 직무는 바꾸지 않음. 관리자가 고친 직무를 덮어쓰지 않기 위함
 */
@Service
class PostingRecheckApplyService(
    private val snapshotCommand: JobSnapshotCommand,
    private val crawlCandidateCommand: CrawlCandidateCommand,
    private val summaryCommand: JobSummaryCommand,
    private val contentReader: PostingContentReader,
    private val outboxPublisher: JobSummaryOutboxPublisher,
) {
    @Transactional(readOnly = true)
    fun findPendingIds(limit: Int): List<Long> = snapshotCommand.findPendingApplyIds(limit)

    /**
     * @return 이 호출이 처리했으면 true, 다른 인스턴스가 잡았거나 반영할 요청이 없으면 false
     */
    @Transactional
    fun apply(snapshotId: Long): Boolean {
        val snapshot = snapshotCommand.findPendingApply(snapshotId) ?: return false
        val summary =
            checkNotNull(summaryCommand.findByJobSnapshotId(snapshotId)) {
                "JobSummary not found. snapshotId=$snapshotId"
            }

        val contentChanged = applyContent(snapshot, summary)
        val closed = snapshot.sourceClosedAt?.let(summary::close) ?: false
        if (contentChanged || closed) {
            summaryCommand.update(summary)
            if (summary.isActive) outboxPublisher.publishIndexed(summary)
        }
        snapshot.completeApply()
        snapshotCommand.update(snapshot)

        log.info(
            "[POSTING_RECHECK_APPLIED] summaryId={}, contentChanged={}, closed={}",
            summary.id,
            contentChanged,
            closed,
        )
        return true
    }

    /** 본문을 반영하지 못한 공고. 마감만이라도 반영하고 나머지는 뒤로 미룸 */
    @Transactional
    fun closeAndPostpone(snapshotId: Long) {
        val snapshot = snapshotCommand.findPendingApply(snapshotId) ?: return
        val summary = summaryCommand.findByJobSnapshotId(snapshotId)
        val closedAt = snapshot.sourceClosedAt
        if (summary != null && closedAt != null && summary.close(closedAt)) {
            summaryCommand.update(summary)
            if (summary.isActive) outboxPublisher.publishIndexed(summary)
        }
        snapshot.postponeApply(LocalDateTime.now())
        snapshotCommand.update(snapshot)
    }

    // 내용이 안 바뀐 공고까지 다시 옮기면 해석 규칙이 바뀐 것이 «내용 변경» 으로 보임
    private fun applyContent(
        snapshot: JobSnapshot,
        summary: JobSummary,
    ): Boolean {
        val changedAt = snapshot.contentChangedAt
        if (changedAt == null || changedAt == summary.contentChangedAt) return false
        val url = checkNotNull(snapshot.sourceUrl) { "sourceUrl is missing. snapshotId=${snapshot.id}" }
        val candidate =
            checkNotNull(crawlCandidateCommand.findByUrl(url)) { "CrawlCandidate not found. url=$url" }
        return summary.applyContent(contentReader.read(candidate, summary.closedDate), changedAt)
    }
}
