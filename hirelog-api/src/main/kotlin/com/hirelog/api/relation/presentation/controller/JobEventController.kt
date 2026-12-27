package com.hirelog.api.relation.presentation.controller

import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.relation.application.jobevent.JobEvent
import com.hirelog.api.relation.application.jobevent.JobEventContext
import com.hirelog.api.relation.application.jobevent.JobEventWriteService
import com.hirelog.api.relation.domain.type.JobEventKind
import com.hirelog.api.relation.domain.type.JobScreen
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class JobEventReq(
    val jobSummaryId: Long,
    val kind: JobEventKind,
    val screen: JobScreen? = null,
    val position: Int? = null,
    val sortBy: String? = null,
    val filtered: Boolean? = null,
) {
    fun toEvent() = JobEvent(jobSummaryId, kind, JobEventContext(screen, position, sortBy?.take(MAX_SORT_LENGTH), filtered))

    companion object {
        private const val MAX_SORT_LENGTH = 30
    }
}

@RestController
@RequestMapping("/api/member-job-events")
class JobEventController(
    private val service: JobEventWriteService,
) {
    @PostMapping
    fun append(
        @RequestBody events: List<JobEventReq>,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        service.appendAll(member.memberId, events.map(JobEventReq::toEvent))
        return ResponseEntity.noContent().build()
    }
}
