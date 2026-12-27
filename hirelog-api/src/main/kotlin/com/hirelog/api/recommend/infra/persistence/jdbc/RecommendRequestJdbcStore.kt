package com.hirelog.api.recommend.infra.persistence.jdbc

import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.recommend.application.compute.ComputeProgress
import com.hirelog.api.recommend.application.compute.RecommendRequest
import com.hirelog.api.recommend.application.compute.RecommendRequestStatus
import com.hirelog.api.recommend.application.compute.port.RecommendRequestStore
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.sql.ResultSet
import java.time.LocalDateTime

@Component
class RecommendRequestJdbcStore(
    private val jdbcTemplate: JdbcTemplate,
) : RecommendRequestStore {
    companion object {
        private const val NOW = "timezone('Asia/Seoul', now())"

        // 계산 하나가 50분을 넘으면 수집기가 스스로 끝냄. 그보다 오래된 RUNNING 은 꺼진 수집기가 남긴 기록
        private const val IS_COMPUTING = """
            EXISTS (SELECT 1 FROM pipeline_run
                     WHERE job_name IN ('${PipelineRun.RECOMMEND_VECTOR}', '${PipelineRun.RECOMMEND_SCORE}')
                       AND status = 'RUNNING' AND started_at > $NOW - interval '1 hour')
        """

        // 계산은 한 번에 하나라 앞 계산을 기다리는 것은 지연이 아님. 되풀이해 꺼지면 시작 시각이 새로 찍혀 누른 시각으로 셈
        private const val IS_DELAYED = """
            (NOT $IS_COMPUTING
             AND (status = 'WAITING' AND requested_at < $NOW - interval '10 minutes'
                  OR status = 'RUNNING' AND requested_at < $NOW - interval '3 hours'))
        """
        private const val SELECT_SQL =
            "SELECT member_id, status, requested_at, finished_at, ranked_before, $IS_DELAYED AS is_delayed FROM recommend_request"
        private const val FIND_SQL = "$SELECT_SQL WHERE member_id = ?"
        private const val ADD_SQL = """
            INSERT INTO recommend_request (member_id, status, requested_at, ranked_before)
            VALUES (?, 'WAITING', $NOW, ?)
            ON CONFLICT (member_id) DO UPDATE
               SET status = EXCLUDED.status, requested_at = EXCLUDED.requested_at, ranked_before = EXCLUDED.ranked_before,
                   started_at = NULL, finished_at = NULL, notified_at = NULL
             WHERE recommend_request.status IN ('SUCCEEDED', 'FAILED')
        """
        private const val PROGRESS_SQL = """
            SELECT count(*) AS total,
                   count(*) FILTER (WHERE EXISTS (SELECT 1 FROM job_text_vector line
                                                   WHERE line.job_summary_id = posting.id AND line.model = profile.model)) AS done
              FROM job_summary posting CROSS JOIN member_career_profile profile
             WHERE profile.member_id = ? AND posting.is_active
        """
        private const val LOCK_SQL = """
            $SELECT_SQL WHERE status IN ('SUCCEEDED', 'FAILED') AND notified_at IS NULL
             ORDER BY finished_at LIMIT 1 FOR UPDATE SKIP LOCKED
        """
        private const val MARK_SQL = "UPDATE recommend_request SET notified_at = $NOW WHERE member_id = ?"
        private const val HAS_DELAYED_SQL = "SELECT EXISTS (SELECT 1 FROM recommend_request WHERE $IS_DELAYED)"
    }

    override fun find(memberId: Long): RecommendRequest? =
        jdbcTemplate.query(FIND_SQL, { row, _ -> toRequest(row) }, memberId).singleOrNull()

    override fun add(
        memberId: Long,
        rankedBefore: LocalDateTime?,
    ) {
        jdbcTemplate.update(ADD_SQL, memberId, rankedBefore)
    }

    override fun findProgress(memberId: Long): ComputeProgress =
        jdbcTemplate
            .query(PROGRESS_SQL, { row, _ -> ComputeProgress(row.getInt("done"), row.getInt("total")) }, memberId)
            .single()

    override fun lockNextUnnotified(): RecommendRequest? = jdbcTemplate.query(LOCK_SQL, { row, _ -> toRequest(row) }).singleOrNull()

    override fun markNotified(memberId: Long) {
        jdbcTemplate.update(MARK_SQL, memberId)
    }

    override fun hasDelayed(): Boolean = jdbcTemplate.queryForObject(HAS_DELAYED_SQL, Boolean::class.java) == true

    private fun toRequest(row: ResultSet) =
        RecommendRequest(
            memberId = row.getLong("member_id"),
            status = RecommendRequestStatus.valueOf(row.getString("status")),
            requestedAt = row.getTimestamp("requested_at").toLocalDateTime(),
            finishedAt = row.getTimestamp("finished_at")?.toLocalDateTime(),
            rankedBefore = row.getTimestamp("ranked_before")?.toLocalDateTime(),
            isDelayed = row.getBoolean("is_delayed"),
        )
}
