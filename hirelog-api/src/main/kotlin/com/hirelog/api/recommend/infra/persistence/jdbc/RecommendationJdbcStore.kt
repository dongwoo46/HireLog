package com.hirelog.api.recommend.infra.persistence.jdbc

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.hirelog.api.job.domain.type.JobGroup
import com.hirelog.api.recommend.application.ranking.port.RecommendationStore
import com.hirelog.api.recommend.domain.PostingPrediction
import com.hirelog.api.recommend.domain.RecommendWeights
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.sql.ResultSet
import java.time.LocalDate
import java.time.LocalDateTime

@Component
class RecommendationJdbcStore(
    private val jdbcTemplate: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) : RecommendationStore {
    companion object {
        private const val FIND_LATEST_SQL = "SELECT max(computed_at) FROM recommend_prediction WHERE member_id = ?"
        private const val FIND_PREDICTIONS_SQL = """
            SELECT DISTINCT ON (prediction.job_summary_id)
                   prediction.job_summary_id, prediction.scores::text AS scores, prediction.evidence::text AS evidence,
                   prediction.readiness::text AS readiness, posting.position_category_name,
                   posting.posting_status = 'OPEN' AND (posting.closed_date IS NULL OR posting.closed_date >= ?) AS is_open
              FROM recommend_prediction prediction
              JOIN job_summary posting ON posting.id = prediction.job_summary_id AND posting.is_active
             WHERE prediction.member_id = ? AND prediction.computed_at <= ?
             ORDER BY prediction.job_summary_id, prediction.computed_at DESC
        """
        private const val FIND_WEIGHTS_SQL = "SELECT weights::text FROM member_recommend_weight WHERE member_id = ?"
        private const val SAVE_WEIGHTS_SQL = """
            INSERT INTO member_recommend_weight (member_id, weights, updated_at) VALUES (?, ?::jsonb, ?)
            ON CONFLICT (member_id) DO UPDATE SET weights = EXCLUDED.weights, updated_at = EXCLUDED.updated_at
        """
    }

    override fun findLatestTime(memberId: Long): LocalDateTime? =
        jdbcTemplate.queryForObject(FIND_LATEST_SQL, LocalDateTime::class.java, memberId)

    override fun findPredictions(
        memberId: Long,
        asOf: LocalDateTime,
    ): List<PostingPrediction> = jdbcTemplate.query(FIND_PREDICTIONS_SQL, { row, _ -> toPrediction(row) }, LocalDate.now(), memberId, asOf)

    override fun findWeights(memberId: Long): RecommendWeights? =
        jdbcTemplate
            .queryForList(FIND_WEIGHTS_SQL, String::class.java, memberId)
            .singleOrNull()
            ?.let { RecommendWeights(objectMapper.readValue(it)) }

    override fun saveWeights(
        memberId: Long,
        weights: RecommendWeights,
    ) {
        jdbcTemplate.update(SAVE_WEIGHTS_SQL, memberId, objectMapper.writeValueAsString(weights.values), LocalDateTime.now())
    }

    private fun toPrediction(row: ResultSet) =
        PostingPrediction(
            jobSummaryId = row.getLong("job_summary_id"),
            jobGroup = row.getString("position_category_name").let { name -> JobGroup.entries.find { name in it.categoryNames } },
            isOpen = row.getBoolean("is_open"),
            scores = objectMapper.readValue(row.getString("scores")),
            evidence = objectMapper.readValue(row.getString("evidence")),
            readiness = objectMapper.readValue(row.getString("readiness")),
        )
}
