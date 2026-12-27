package com.hirelog.api.recommend.infra.persistence.jdbc

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.hirelog.api.job.domain.type.JobGroup
import com.hirelog.api.recommend.application.ranking.port.RecommendationStore
import com.hirelog.api.recommend.domain.LearnedTaste
import com.hirelog.api.recommend.domain.PostingReason
import com.hirelog.api.recommend.domain.PostingScore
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
    private val tasteMapper = LearnedTasteRowMapper(objectMapper)

    companion object {
        private const val FIND_LATEST_SQL = """
            SELECT GREATEST((SELECT max(computed_at) FROM recommend_prediction WHERE member_id = ?),
                            (SELECT max(created_at) FROM recommend_model WHERE member_id = ?))
        """
        private const val FIND_TASTE_SQL = """
            SELECT status, parameters::text AS parameters, validation::text AS validation, sample_count
              FROM recommend_model WHERE member_id = ? AND created_at <= ?
             ORDER BY created_at DESC, id DESC LIMIT 1
        """
        private const val FIND_SCORES_SQL = """
            SELECT DISTINCT ON (prediction.job_summary_id)
                   prediction.job_summary_id, prediction.scores::text AS scores, posting.position_category_name,
                   prediction.readiness ->> 'shortYears' IS NOT NULL AS is_short_of_years,
                   posting.posting_status = 'OPEN' AND (posting.closed_date IS NULL OR posting.closed_date >= ?) AS is_open
              FROM recommend_prediction prediction
              JOIN job_summary posting ON posting.id = prediction.job_summary_id AND posting.is_active
             WHERE prediction.member_id = ? AND prediction.computed_at <= ?
             ORDER BY prediction.job_summary_id, prediction.computed_at DESC
        """
        private const val FIND_REASONS_SQL = """
            SELECT DISTINCT ON (job_summary_id) job_summary_id, evidence::text AS evidence, readiness::text AS readiness
              FROM recommend_prediction
             WHERE member_id = ? AND computed_at <= ? AND job_summary_id = ANY (?)
             ORDER BY job_summary_id, computed_at DESC
        """
        private const val FIND_WEIGHTS_SQL = "SELECT weights::text FROM member_recommend_weight WHERE member_id = ?"
        private const val SAVE_WEIGHTS_SQL = """
            INSERT INTO member_recommend_weight (member_id, weights, updated_at) VALUES (?, ?::jsonb, ?)
            ON CONFLICT (member_id) DO UPDATE SET weights = EXCLUDED.weights, updated_at = EXCLUDED.updated_at
        """
    }

    override fun findLatestTime(memberId: Long): LocalDateTime? =
        jdbcTemplate.queryForObject(FIND_LATEST_SQL, LocalDateTime::class.java, memberId, memberId)

    override fun findScores(
        memberId: Long,
        asOf: LocalDateTime,
    ): List<PostingScore> = jdbcTemplate.query(FIND_SCORES_SQL, { row, _ -> toScore(row) }, LocalDate.now(), memberId, asOf)

    override fun findReasons(
        memberId: Long,
        asOf: LocalDateTime,
        jobSummaryIds: Collection<Long>,
    ): Map<Long, PostingReason> =
        jdbcTemplate
            .query(
                FIND_REASONS_SQL,
                { row, _ -> row.getLong("job_summary_id") to toReason(row) },
                memberId,
                asOf,
                jobSummaryIds.toTypedArray(),
            ).toMap()

    override fun findTaste(
        memberId: Long,
        asOf: LocalDateTime,
    ): LearnedTaste? = jdbcTemplate.query(FIND_TASTE_SQL, tasteMapper, memberId, asOf).singleOrNull()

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

    private fun toScore(row: ResultSet) =
        PostingScore(
            jobSummaryId = row.getLong("job_summary_id"),
            jobGroup = row.getString("position_category_name").let { name -> JobGroup.entries.find { name in it.categoryNames } },
            isOpen = row.getBoolean("is_open"),
            scores = objectMapper.readValue(row.getString("scores")),
            isShortOfYears = row.getBoolean("is_short_of_years"),
        )

    private fun toReason(row: ResultSet) =
        PostingReason(
            evidence = objectMapper.readValue(row.getString("evidence")),
            readiness = objectMapper.readValue(row.getString("readiness")),
        )
}
