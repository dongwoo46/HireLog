package com.hirelog.api.relation.infra.persistence.jdbc

import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.relation.application.jobevent.JobEventContext
import com.hirelog.api.relation.application.jobevent.port.JobEventCommand
import com.hirelog.api.relation.domain.type.JobEventKind
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.time.LocalDateTime

@Component
class JobEventJdbcCommand(
    private val jdbcTemplate: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) : JobEventCommand {
    companion object {
        private const val INSERT_SQL = """
            INSERT INTO member_job_event (member_id, job_summary_id, kind, context, occurred_at)
            SELECT ?, summary.id, ?, ?::jsonb, ? FROM job_summary summary WHERE summary.id = ?
            ON CONFLICT DO NOTHING
        """
    }

    override fun append(
        memberId: Long,
        jobSummaryId: Long,
        kind: JobEventKind,
        context: JobEventContext,
    ) {
        jdbcTemplate.update(
            INSERT_SQL,
            memberId,
            kind.name,
            objectMapper.writeValueAsString(context),
            LocalDateTime.now(),
            jobSummaryId,
        )
    }
}
