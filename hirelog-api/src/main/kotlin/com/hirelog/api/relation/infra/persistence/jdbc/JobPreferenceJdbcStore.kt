package com.hirelog.api.relation.infra.persistence.jdbc

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.hirelog.api.relation.application.jobpreference.JobPreference
import com.hirelog.api.relation.application.jobpreference.port.JobPreferenceStore
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.sql.ResultSet
import java.time.LocalDateTime

@Component
class JobPreferenceJdbcStore(
    private val jdbcTemplate: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) : JobPreferenceStore {
    companion object {
        private const val FIND_SQL = """
            SELECT skills::text AS skills, wanted_domains::text AS wanted_domains, avoided_domains::text AS avoided_domains,
                   current_company_profile_id, base_salary
              FROM member_job_preference WHERE member_id = ?
        """
        private const val UPSERT_SQL = """
            INSERT INTO member_job_preference
                (member_id, skills, wanted_domains, avoided_domains, current_company_profile_id, base_salary, created_at, updated_at)
            VALUES (?, ?::jsonb, ?::jsonb, ?::jsonb, ?, ?, ?, ?)
            ON CONFLICT (member_id) DO UPDATE
               SET skills = EXCLUDED.skills, wanted_domains = EXCLUDED.wanted_domains,
                   avoided_domains = EXCLUDED.avoided_domains, base_salary = EXCLUDED.base_salary,
                   current_company_profile_id = EXCLUDED.current_company_profile_id, updated_at = EXCLUDED.updated_at
        """
        private const val FIND_SAVED_SKILLS_SQL = """
            SELECT btrim(tech) AS skill
              FROM member_job_summary mine
              JOIN job_summary summary ON summary.id = mine.job_summary_id
             CROSS JOIN LATERAL unnest(string_to_array(summary.tech_stack, ',')) AS tech
             WHERE mine.member_id = ? AND mine.save_type <> 'UNSAVED' AND btrim(tech) <> ''
             GROUP BY btrim(tech) ORDER BY count(*) DESC, btrim(tech) LIMIT ?
        """
        private const val EXISTS_COMPANY_SQL = "SELECT EXISTS (SELECT 1 FROM company_profile WHERE id = ?)"
    }

    override fun find(memberId: Long): JobPreference? =
        jdbcTemplate.query(FIND_SQL, { row, _ -> toPreference(row) }, memberId).singleOrNull()

    override fun upsert(
        memberId: Long,
        preference: JobPreference,
    ) {
        val now = LocalDateTime.now()
        jdbcTemplate.update(
            UPSERT_SQL,
            memberId,
            objectMapper.writeValueAsString(preference.skills),
            objectMapper.writeValueAsString(preference.wantedDomains),
            objectMapper.writeValueAsString(preference.avoidedDomains),
            preference.currentCompanyProfileId,
            preference.baseSalary,
            now,
            now,
        )
    }

    override fun findSkillsOfSavedPostings(
        memberId: Long,
        limit: Int,
    ): List<String> = jdbcTemplate.queryForList(FIND_SAVED_SKILLS_SQL, String::class.java, memberId, limit)

    override fun existsCompany(companyProfileId: Long): Boolean =
        jdbcTemplate.queryForObject(EXISTS_COMPANY_SQL, Boolean::class.java, companyProfileId) == true

    private fun toPreference(row: ResultSet) =
        JobPreference(
            skills = objectMapper.readValue(row.getString("skills")),
            wantedDomains = objectMapper.readValue(row.getString("wanted_domains")),
            avoidedDomains = objectMapper.readValue(row.getString("avoided_domains")),
            currentCompanyProfileId = row.getObject("current_company_profile_id") as Long?,
            baseSalary = row.getObject("base_salary") as Long?,
        )
}
