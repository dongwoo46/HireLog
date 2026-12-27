package com.hirelog.api.relation.infra.persistence.jdbc

import com.hirelog.api.relation.application.companyinterest.port.CompanyInterestCommand
import com.hirelog.api.relation.domain.type.CompanyInterestLevel
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.time.LocalDateTime

@Component
class CompanyInterestJdbcCommand(
    private val jdbcTemplate: JdbcTemplate,
) : CompanyInterestCommand {
    companion object {
        private const val UPSERT_SQL = """
            INSERT INTO member_company_interest (member_id, company_profile_id, level, created_at, updated_at)
            SELECT ?, profile.id, ?, ?, ? FROM company_profile profile WHERE profile.id = ?
            ON CONFLICT (member_id, company_profile_id)
            DO UPDATE SET level = EXCLUDED.level, updated_at = EXCLUDED.updated_at
        """
        private const val DELETE_SQL = "DELETE FROM member_company_interest WHERE member_id = ? AND company_profile_id = ?"
    }

    override fun upsert(
        memberId: Long,
        companyProfileId: Long,
        level: CompanyInterestLevel,
    ): Boolean {
        val now = LocalDateTime.now()
        return jdbcTemplate.update(UPSERT_SQL, memberId, level.name, now, now, companyProfileId) > 0
    }

    override fun delete(
        memberId: Long,
        companyProfileId: Long,
    ) {
        jdbcTemplate.update(DELETE_SQL, memberId, companyProfileId)
    }
}
