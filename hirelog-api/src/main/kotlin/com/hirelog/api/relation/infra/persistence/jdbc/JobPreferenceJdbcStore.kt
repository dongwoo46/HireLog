package com.hirelog.api.relation.infra.persistence.jdbc

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.hirelog.api.relation.application.jobpreference.ChosenWorkplace
import com.hirelog.api.relation.application.jobpreference.CurrentCompanyChoice
import com.hirelog.api.relation.application.jobpreference.JobPreference
import com.hirelog.api.relation.application.jobpreference.port.CurrentCompanyRecord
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
        // 등록한 번호의 회사는 수집되면 저절로 이어짐
        private const val CURRENT_COMPANY = """
              FROM member_job_preference preference
              LEFT JOIN company_profile registered
                ON registered.platform = CASE WHEN preference.current_company_workplace IS NULL THEN 'WANTED' ELSE 'NPS' END
               AND registered.external_id = preference.current_company_external_id
              LEFT JOIN company_source_data wanted
                ON wanted.company_profile_id = COALESCE(preference.current_company_profile_id, registered.id)
               AND wanted.source = 'WANTED'
             WHERE preference.member_id = ?
        """
        private const val CURRENT_COMPANY_ID = "COALESCE(preference.current_company_profile_id, registered.id)"

        // 등록했지만 아직 못 읽은 회사는 견줄 값이 없어 비움
        private const val FIND_SQL = """
            SELECT preference.skills::text AS skills, preference.wanted_domains::text AS wanted_domains,
                   preference.avoided_domains::text AS avoided_domains, preference.base_salary,
                   preference.current_tech_practices::text AS current_tech_practices,
                   CASE WHEN preference.current_company_profile_id IS NOT NULL OR wanted.status = 'FETCHED'
                             OR preference.current_company_workplace IS NOT NULL
                        THEN $CURRENT_COMPANY_ID END AS current_company_profile_id
            $CURRENT_COMPANY
        """
        private const val FIND_CURRENT_COMPANY_SQL = """
            SELECT $CURRENT_COMPANY_ID AS company_profile_id, preference.current_company_external_id AS external_id,
                   preference.current_company_former_name AS former_name, wanted.status AS wanted_status,
                   preference.current_company_workplace::text AS workplace
            $CURRENT_COMPANY
               AND (preference.current_company_profile_id IS NOT NULL OR preference.current_company_external_id IS NOT NULL)
        """
        private const val SAVE_CURRENT_COMPANY_SQL = """
            INSERT INTO member_job_preference
                (member_id, skills, wanted_domains, avoided_domains, current_company_profile_id, current_company_external_id,
                 current_company_former_name, current_company_registered_at, current_company_workplace, created_at, updated_at)
            VALUES (?, '[]', '[]', '[]', ?, ?, ?, timezone('Asia/Seoul', now()), ?::jsonb, ?, ?)
            ON CONFLICT (member_id) DO UPDATE
               SET current_company_profile_id = EXCLUDED.current_company_profile_id,
                   current_company_external_id = EXCLUDED.current_company_external_id,
                   current_company_former_name = EXCLUDED.current_company_former_name,
                   current_company_registered_at = EXCLUDED.current_company_registered_at,
                   current_company_workplace = EXCLUDED.current_company_workplace, updated_at = EXCLUDED.updated_at
        """
        private const val CLEAR_CURRENT_COMPANY_SQL = """
            UPDATE member_job_preference
               SET current_company_profile_id = NULL, current_company_external_id = NULL,
                   current_company_former_name = NULL, current_company_registered_at = NULL,
                   current_company_workplace = NULL, updated_at = ?
             WHERE member_id = ?
        """
        private const val UPSERT_SQL = """
            INSERT INTO member_job_preference
                (member_id, skills, wanted_domains, avoided_domains, current_tech_practices, base_salary, created_at, updated_at)
            VALUES (?, ?::jsonb, ?::jsonb, ?::jsonb, ?::jsonb, ?, ?, ?)
            ON CONFLICT (member_id) DO UPDATE
               SET skills = EXCLUDED.skills, wanted_domains = EXCLUDED.wanted_domains,
                   avoided_domains = EXCLUDED.avoided_domains, base_salary = EXCLUDED.base_salary,
                   current_tech_practices = EXCLUDED.current_tech_practices, updated_at = EXCLUDED.updated_at
        """
        private const val FIND_SAVED_SKILLS_SQL = """
            SELECT btrim(tech) AS skill
              FROM member_job_summary mine
              JOIN job_summary summary ON summary.id = mine.job_summary_id
             CROSS JOIN LATERAL unnest(string_to_array(summary.tech_stack, ',')) AS tech
             WHERE mine.member_id = ? AND mine.save_type <> 'UNSAVED' AND btrim(tech) <> ''
             GROUP BY btrim(tech) ORDER BY count(*) DESC, btrim(tech) LIMIT ?
        """
        private const val EXISTS_COMPANY_SQL = "SELECT EXISTS (SELECT 1 FROM company_profile WHERE id = ? AND platform = 'WANTED')"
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
            objectMapper.writeValueAsString(preference.currentTechPractices),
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

    override fun findCurrentCompany(memberId: Long): CurrentCompanyRecord? =
        jdbcTemplate
            .query(
                FIND_CURRENT_COMPANY_SQL,
                { row, _ ->
                    CurrentCompanyRecord(
                        companyProfileId = row.getObject("company_profile_id") as Long?,
                        externalId = row.getString("external_id"),
                        formerName = row.getString("former_name"),
                        wantedStatus = row.getString("wanted_status"),
                        workplace = row.getString("workplace")?.let { objectMapper.readValue<ChosenWorkplace>(it) },
                    )
                },
                memberId,
            ).singleOrNull()

    override fun saveCurrentCompany(
        memberId: Long,
        choice: CurrentCompanyChoice,
    ) {
        val now = LocalDateTime.now()
        jdbcTemplate.update(
            SAVE_CURRENT_COMPANY_SQL,
            memberId,
            choice.companyProfileId,
            choice.externalId,
            choice.formerName,
            choice.workplace?.let(objectMapper::writeValueAsString),
            now,
            now,
        )
    }

    override fun clearCurrentCompany(memberId: Long) {
        jdbcTemplate.update(CLEAR_CURRENT_COMPANY_SQL, LocalDateTime.now(), memberId)
    }

    private fun toPreference(row: ResultSet) =
        JobPreference(
            skills = objectMapper.readValue(row.getString("skills")),
            wantedDomains = objectMapper.readValue(row.getString("wanted_domains")),
            avoidedDomains = objectMapper.readValue(row.getString("avoided_domains")),
            currentCompanyProfileId = row.getObject("current_company_profile_id") as Long?,
            baseSalary = row.getObject("base_salary") as Long?,
            currentTechPractices = objectMapper.readValue(row.getString("current_tech_practices")),
        )
}
