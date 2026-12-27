package com.hirelog.api.relation.infra.persistence.jdbc

import com.hirelog.api.relation.application.memberjobsummary.port.RatingQueueQuery
import com.hirelog.api.relation.domain.type.RatingSource
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.util.UUID

@Component
class RatingQueueJdbcQuery(
    private val jdbcTemplate: JdbcTemplate,
) : RatingQueueQuery {
    companion object {
        private const val COUNT_SQL = "SELECT count(*) FROM member_job_summary WHERE member_id = ? AND rating_source = ?"

        // 연차는 신입, 1~3년, 4~6년, 7년 이상으로 묶음. 모르면 -1
        private const val FIND_SQL = """
            WITH candidate AS (
                SELECT summary.id, summary.position_id,
                       COALESCE(LEAST((summary.min_years + 2) / 3, 3), -1) AS years_group,
                       md5(summary.id || '-' || ?) AS shuffled
                  FROM job_summary summary
                 WHERE summary.is_active
                   AND summary.posting_status = 'OPEN'
                   AND (summary.closed_date IS NULL OR summary.closed_date >= ?)
                   AND NOT EXISTS (SELECT 1 FROM member_job_summary mine
                                    WHERE mine.member_id = ? AND mine.job_summary_id = summary.id
                                      AND mine.fit_rating IS NOT NULL)
                   AND NOT EXISTS (SELECT 1 FROM crawl_candidate posting
                                     JOIN company_profile company
                                       ON company.platform = posting.platform
                                      AND company.external_id = posting.detail #>> '{payload,company,company_id}'
                                     JOIN member_company_interest interest ON interest.company_profile_id = company.id
                                    WHERE posting.url = summary.source_url
                                      AND interest.member_id = ? AND interest.level = 'EXCLUDED')
            ), ranked AS (
                SELECT id, shuffled, row_number() OVER (PARTITION BY position_id, years_group ORDER BY shuffled) AS turn
                  FROM candidate
            )
            SELECT id FROM ranked ORDER BY turn, shuffled LIMIT ?
        """
    }

    override fun countFirstRound(memberId: Long): Int =
        jdbcTemplate.queryForObject(COUNT_SQL, Int::class.java, memberId, RatingSource.FIRST_ROUND.name) ?: 0

    override fun findUnrated(
        memberId: Long,
        limit: Int,
    ): List<Long> {
        // 열 때마다 새 순서. 직무와 연차가 번갈아 나오는 것은 SQL 이 지킴
        val seed = UUID.randomUUID().toString()
        return jdbcTemplate.queryForList(FIND_SQL, Long::class.java, seed, LocalDate.now(), memberId, memberId, limit)
    }
}
