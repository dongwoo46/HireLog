package com.hirelog.api.company.infra.persistence.jdbc

import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.company.application.port.CompanyAddPort
import com.hirelog.api.company.domain.ChosenWorkplace
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/** 수집기가 다음 회차에 채울 회사를 등록. CHOSEN 행은 수집기의 대조 기준(gov_repository.py) */
@Component
class CompanyAddJdbcAdapter(
    private val jdbcTemplate: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) : CompanyAddPort {
    companion object {
        // 이미 있는 회사의 번호도 받으려고 UPDATE. 수집 실패로 이름이 빈 프로필만 고른 이름으로 채움
        private const val UPSERT_PROFILE_SQL = """
            INSERT INTO company_profile (platform, external_id, name) VALUES ('WANTED', ?, ?)
            ON CONFLICT (platform, external_id) DO UPDATE SET name = COALESCE(NULLIF(company_profile.name, ''), EXCLUDED.name)
            RETURNING id
        """

        // 모은 회사는 남이 고른 사업장으로 대조 기준이 바뀌지 않게, 사라진 회사는 수집 대상이 되지 않게 제외
        private const val INSERT_CHOSEN_SQL = """
            INSERT INTO company_source_data (company_profile_id, source, status, payload, fetched_at)
            SELECT ?, 'CHOSEN', 'FETCHED', ?::jsonb, timezone('Asia/Seoul', now())
             WHERE NOT EXISTS (SELECT 1 FROM company_source_data
                                WHERE company_profile_id = ? AND source = 'WANTED' AND status IN ('FETCHED', 'GONE'))
            ON CONFLICT (company_profile_id, source) DO NOTHING
        """
    }

    @Transactional
    override fun add(
        externalId: String,
        workplace: ChosenWorkplace,
    ): Long {
        val id =
            checkNotNull(jdbcTemplate.queryForObject(UPSERT_PROFILE_SQL, Long::class.java, externalId, workplace.name)) {
                "company profile not saved. externalId=$externalId"
            }
        jdbcTemplate.update(INSERT_CHOSEN_SQL, id, objectMapper.writeValueAsString(workplace), id)
        return id
    }
}
