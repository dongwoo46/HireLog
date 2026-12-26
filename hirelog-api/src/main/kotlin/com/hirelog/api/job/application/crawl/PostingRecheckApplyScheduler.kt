package com.hirelog.api.job.application.crawl

import com.hirelog.api.common.logging.log
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.domain.IncidentKind
import org.springframework.core.NestedRuntimeException
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * 다시 읽은 공고 반영 스케줄러
 *
 * 정책:
 * - 멀티 인스턴스: 공고별 FOR UPDATE SKIP LOCKED 로 중복 반영 방지 (분산 락 불필요)
 * - 한 건이 실패해도 나머지를 반영하고 실패는 장애로 기록
 */
@Component
class PostingRecheckApplyScheduler(
    private val applyService: PostingRecheckApplyService,
    private val incidentService: IncidentWriteService,
) {
    @Scheduled(cron = "0 */10 * * * *")
    fun applyPending() {
        val ids = applyService.findPendingIds(BATCH_SIZE)
        val applied = ids.count(::applySafely)
        if (ids.isNotEmpty()) log.info("[POSTING_RECHECK_APPLY_COMPLETE] pending={}, applied={}", ids.size, applied)
    }

    // DB·트랜잭션 오류, 공고나 원본 없음, 읽을 수 없는 원본
    private fun applySafely(snapshotId: Long): Boolean =
        try {
            applyService.apply(snapshotId)
        } catch (e: OptimisticLockingFailureException) {
            // 관리자가 같은 공고를 고치는 중. 요청이 남아 다음 주기에 반영
            log.warn("[POSTING_RECHECK_APPLY_CONFLICT] snapshotId={}", snapshotId, e)
            false
        } catch (e: NestedRuntimeException) {
            reportFailure(snapshotId, e)
        } catch (e: IllegalStateException) {
            reportFailure(snapshotId, e)
        } catch (e: IllegalArgumentException) {
            reportFailure(snapshotId, e)
        }

    // 메시지에는 접속 정보나 SQL 이 실릴 수 있어 장애 기록에는 예외 종류만 남김
    private fun reportFailure(
        snapshotId: Long,
        cause: RuntimeException,
    ): Boolean {
        log.error("[POSTING_RECHECK_APPLY_FAILED] snapshotId={}", snapshotId, cause)
        incidentService.raise(
            IncidentKind.POSTING_UPDATE_FAILED,
            "다시 읽은 공고를 화면에 반영하지 못했어요.",
            mapOf("snapshotId" to snapshotId, "error" to cause.javaClass.simpleName),
        )
        postponeSafely(snapshotId)
        return false
    }

    // 뒤로 미루기까지 실패해도 요청이 남아 다음 주기에 다시 시도됨. 여기서 던지면 나머지 공고를 못 읽음
    private fun postponeSafely(snapshotId: Long) {
        try {
            applyService.closeAndPostpone(snapshotId)
        } catch (e: NestedRuntimeException) {
            log.warn("[POSTING_RECHECK_POSTPONE_FAILED] snapshotId={}", snapshotId, e)
        }
    }

    companion object {
        // 수집기가 한 시간에 최대 10건을 다시 읽음
        private const val BATCH_SIZE = 20
    }
}
