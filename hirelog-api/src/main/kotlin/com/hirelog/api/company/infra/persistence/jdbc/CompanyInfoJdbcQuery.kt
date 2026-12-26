package com.hirelog.api.company.infra.persistence.jdbc

import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRawData
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component

/**
 * 수집기(Python)만 쓰는 테이블이라 엔티티 없이 읽음
 *
 * 공고 주소, 회사 번호, 출처가 모두 UNIQUE 라 결과는 최대 1행
 */
@Component
class CompanyInfoJdbcQuery(
    private val jdbcTemplate: JdbcTemplate
) : CompanyInfoQuery {

    companion object {
        private const val FIND_WANTED_SQL = """
            SELECT data.payload::text AS payload, data.fetched_at
              FROM crawl_candidate candidate
              JOIN company_profile profile
                ON profile.platform = candidate.platform
               AND profile.external_id = candidate.detail #>> '{payload,company,company_id}'
              JOIN company_source_data data
                ON data.company_profile_id = profile.id
               AND data.source = 'WANTED' AND data.status = 'FETCHED'
             WHERE candidate.url = ?
        """
    }

    override fun findWantedByPostingUrl(postingUrl: String): CompanyRawData? =
        jdbcTemplate.query(
            FIND_WANTED_SQL,
            { row, _ -> CompanyRawData(row.getString("payload"), row.getTimestamp("fetched_at").toLocalDateTime()) },
            postingUrl
        ).singleOrNull()
}
