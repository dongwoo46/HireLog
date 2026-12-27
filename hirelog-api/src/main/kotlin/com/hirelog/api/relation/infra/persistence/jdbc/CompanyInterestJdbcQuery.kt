package com.hirelog.api.relation.infra.persistence.jdbc

import com.hirelog.api.relation.application.companyinterest.port.CompanyInterestQuery
import com.hirelog.api.relation.domain.type.CompanyInterestLevel
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component

@Component
class CompanyInterestJdbcQuery(
    private val jdbcTemplate: JdbcTemplate,
) : CompanyInterestQuery {
    companion object {
        private const val FIND_SQL = "SELECT company_profile_id, level FROM member_company_interest WHERE member_id = ?"
    }

    override fun findLevels(memberId: Long): Map<Long, CompanyInterestLevel> =
        jdbcTemplate
            .query(
                FIND_SQL,
                { row, _ -> row.getLong("company_profile_id") to CompanyInterestLevel.valueOf(row.getString("level")) },
                memberId,
            ).toMap()
}
