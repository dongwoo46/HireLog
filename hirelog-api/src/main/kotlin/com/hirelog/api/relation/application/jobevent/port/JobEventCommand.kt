package com.hirelog.api.relation.application.jobevent.port

import com.hirelog.api.relation.application.jobevent.JobEventContext
import com.hirelog.api.relation.domain.type.JobEventKind

interface JobEventCommand {
    /** 없는 공고와, 오늘 이미 남긴 SHOWN 은 저장하지 않음 */
    fun append(
        memberId: Long,
        jobSummaryId: Long,
        kind: JobEventKind,
        context: JobEventContext,
    )
}
