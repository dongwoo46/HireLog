package com.hirelog.api.relation.application.jobevent

import com.hirelog.api.relation.application.jobevent.port.JobEventCommand
import com.hirelog.api.relation.domain.type.JobEventKind
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 화면이 보낸 행동 기록 */
data class JobEvent(
    val jobSummaryId: Long,
    val kind: JobEventKind,
    val context: JobEventContext = JobEventContext(),
)

@Service
class JobEventWriteService(
    private val command: JobEventCommand,
) {
    companion object {
        const val MAX_BATCH = 100
        private val FROM_SCREEN = setOf(JobEventKind.SHOWN, JobEventKind.OPENED, JobEventKind.SOURCE_OPENED)
    }

    @Transactional
    fun appendAll(
        memberId: Long,
        events: List<JobEvent>,
    ) {
        require(events.size <= MAX_BATCH) { "events must be at most $MAX_BATCH" }
        require(events.all { it.kind in FROM_SCREEN }) { "kind is not allowed from the screen" }
        // 겹치는 요청끼리 같은 순서로 넣어 서로 기다리다 멈추지 않게 함
        events.sortedBy { it.jobSummaryId }.forEach { command.append(memberId, it.jobSummaryId, it.kind, it.context) }
    }
}
