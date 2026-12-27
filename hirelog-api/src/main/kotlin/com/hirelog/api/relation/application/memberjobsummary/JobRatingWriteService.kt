package com.hirelog.api.relation.application.memberjobsummary

import com.hirelog.api.common.exception.EntityNotFoundException
import com.hirelog.api.relation.application.jobevent.JobEventContext
import com.hirelog.api.relation.application.jobevent.port.JobEventCommand
import com.hirelog.api.relation.domain.model.JobRating
import com.hirelog.api.relation.domain.type.JobEventKind
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 평점과 그 이력을 함께 커밋 */
@Service
@Transactional
class JobRatingWriteService(
    private val command: MemberJobSummaryCommand,
    private val eventCommand: JobEventCommand,
) {
    /** 저장하지 않은 공고는 저장 해제 상태로 평점만 남김 */
    fun rate(
        memberId: Long,
        jobSummaryId: Long,
        rating: JobRating,
    ) {
        command.insertUnsavedIfAbsent(memberId, jobSummaryId)
        val summary =
            command.findEntityForUpdate(memberId, jobSummaryId)
                ?: throw EntityNotFoundException("JobSummary", jobSummaryId)
        if (rating.hasSameContent(summary.rating)) return

        summary.rate(rating)
        command.save(summary)
        eventCommand.append(memberId, jobSummaryId, JobEventKind.RATED, JobEventContext(rating = rating))
    }

    /** 평점이 없으면 아무것도 하지 않음 */
    fun clear(
        memberId: Long,
        jobSummaryId: Long,
    ) {
        val summary = command.findEntityForUpdate(memberId, jobSummaryId)
        if (summary?.rating == null) return

        summary.clearRating()
        command.save(summary)
        eventCommand.append(memberId, jobSummaryId, JobEventKind.RATING_CLEARED, JobEventContext())
    }
}
