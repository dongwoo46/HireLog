package com.hirelog.api.recommend.infra.persistence.jdbc

import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.member.domain.MemberStatus
import com.hirelog.api.recommend.application.feature.FeaturePosting
import com.hirelog.api.recommend.application.feature.RecommendFeature
import com.hirelog.api.recommend.application.feature.port.RecommendFeatureStore
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.sql.ResultSet
import java.time.LocalDate
import java.time.LocalDateTime

@Component
class RecommendFeatureJdbcStore(
    private val jdbcTemplate: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) : RecommendFeatureStore {
    companion object {
        private const val BATCH_SIZE = 200
        private const val FIND_POSTINGS_SQL = """
            SELECT id, tech_stack, company_domain, min_years, max_years,
                   posting_status = 'OPEN' AND (closed_date IS NULL OR closed_date >= ?) AS is_open
              FROM job_summary WHERE is_active ORDER BY id
        """
        private const val FIND_MEMBERS_SQL = """
            SELECT profile.member_id FROM member_career_profile profile
              JOIN member ON member.id = profile.member_id
             WHERE member.status = ? ORDER BY profile.member_id
        """
        private const val FIND_COMPANIES_SQL = """
            SELECT job_summary_id, (features #>> '{company,companyId}')::bigint AS company_id
              FROM recommend_feature WHERE member_id = ?
        """
        private const val UPSERT_SQL = """
            INSERT INTO recommend_feature (member_id, job_summary_id, features, computed_at) VALUES (?, ?, ?::jsonb, ?)
            ON CONFLICT (member_id, job_summary_id) DO UPDATE
               SET features = EXCLUDED.features, computed_at = EXCLUDED.computed_at
             WHERE recommend_feature.features <> EXCLUDED.features
        """
    }

    override fun findPostings(): List<FeaturePosting> = jdbcTemplate.query(FIND_POSTINGS_SQL, { row, _ -> toPosting(row) }, LocalDate.now())

    override fun findMemberIds(): List<Long> = jdbcTemplate.queryForList(FIND_MEMBERS_SQL, Long::class.java, MemberStatus.ACTIVE.name)

    override fun findCompanyIds(memberId: Long): Map<Long, Long?> =
        jdbcTemplate
            .query(FIND_COMPANIES_SQL, { row, _ ->
                row.getLong("job_summary_id") to row.getString("company_id")?.toLong()
            }, memberId)
            .toMap()

    override fun upsert(
        memberId: Long,
        features: Map<Long, RecommendFeature>,
    ): Int {
        val now = LocalDateTime.now()
        // 두 인스턴스가 함께 써도 같은 순서로 잠금
        val rows =
            features.entries.sortedBy { it.key }.map { (id, value) ->
                arrayOf(memberId, id, objectMapper.writeValueAsString(value), now)
            }
        return rows.chunked(BATCH_SIZE).sumOf { jdbcTemplate.batchUpdate(UPSERT_SQL, it).sum() }
    }

    private fun toPosting(row: ResultSet) =
        FeaturePosting(
            id = row.getLong("id"),
            techStackParsed =
                row
                    .getString("tech_stack")
                    .orEmpty()
                    .split(",")
                    .map(String::trim)
                    .filter(String::isNotEmpty),
            companyDomain = row.getString("company_domain"),
            minYears = row.getObject("min_years", Integer::class.java)?.toInt(),
            maxYears = row.getObject("max_years", Integer::class.java)?.toInt(),
            isOpen = row.getBoolean("is_open"),
        )
}
