package com.hirelog.api.company.infra.persistence.jdbc

import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.company.application.port.CompanyProfileCommand
import com.hirelog.api.company.domain.ChosenWorkplace
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/** 수집기가 다음 회차에 채울 회사를 등록. CHOSEN 행은 수집기의 대조 기준(gov_repository.py) */
@Component
class CompanyAddJdbcAdapter(
    private val jdbcTemplate: JdbcTemplate,
    private val objectMapper: ObjectMapper,
) : CompanyProfileCommand {
    companion object {
        // 이미 있는 회사의 번호도 받으려고 UPDATE. 수집 실패로 이름이 빈 프로필만 고른 이름으로 채움
        private const val UPSERT_PROFILE_SQL = """
            INSERT INTO company_profile (platform, external_id, name) VALUES (?, ?, ?)
            ON CONFLICT (platform, external_id) DO UPDATE SET name = COALESCE(NULLIF(company_profile.name, ''), EXCLUDED.name)
            RETURNING id
        """

        // 국민연금 값을 확인한 회사는 남이 고른 사업장으로 대조 기준이 바뀌지 않게 제외
        private const val INSERT_CHOSEN_SQL = """
            INSERT INTO company_source_data (company_profile_id, source, status, payload, fetched_at)
            SELECT ?, 'CHOSEN', 'FETCHED', ?::jsonb, timezone('Asia/Seoul', now())
             WHERE NOT EXISTS (SELECT 1 FROM company_source_data
                                WHERE company_profile_id = ? AND source = 'NPS' AND status = 'FETCHED')
            ON CONFLICT (company_profile_id, source) DO UPDATE
               SET status = 'FETCHED', payload = EXCLUDED.payload, fetched_at = EXCLUDED.fetched_at, last_error = NULL
             WHERE company_source_data.status = 'NO_MATCH'
        """

        // 원티드 주소만 받은 회사를 수집기가 고르는 표시
        private const val INSERT_WANTED_PENDING_SQL = """
            INSERT INTO company_source_data (company_profile_id, source) VALUES (?, 'WANTED')
            ON CONFLICT (company_profile_id, source) DO NOTHING
        """

        private const val FIND_GONE_SQL =
            "SELECT 1 FROM company_source_data WHERE company_profile_id = ? AND source = 'WANTED' AND status = 'GONE'"

        // 같은 사업장을 이미 가진 회사. 사업장만 골라 추가할 때 중복 방지
        private const val FIND_BY_WORKPLACE_SQL = """
            SELECT company_profile_id FROM company_source_data
             WHERE (source = 'NPS' AND payload #>> '{match,business_no}' = ? AND payload #>> '{workplace,name}' = ?)
                OR (source = 'CHOSEN' AND payload ->> 'businessNo' = ? AND payload ->> 'name' = ?)
             ORDER BY company_profile_id LIMIT 1
        """
    }

    @Transactional
    override fun add(
        wantedNumber: String?,
        workplace: ChosenWorkplace?,
    ): Long {
        if (wantedNumber == null) return addByWorkplace(requireNotNull(workplace) { "원티드 주소나 국민연금 사업장이 필요해요." })
        val id = upsert("WANTED", wantedNumber, workplace?.name.orEmpty())
        if (workplace == null) {
            require(jdbcTemplate.queryForList(FIND_GONE_SQL, id).isEmpty()) { "원티드에서 사라진 회사예요. 주소를 확인해 주세요." }
            jdbcTemplate.update(INSERT_WANTED_PENDING_SQL, id)
        } else {
            choose(id, workplace)
        }
        return id
    }

    private fun addByWorkplace(workplace: ChosenWorkplace): Long {
        jdbcTemplate
            .queryForList(
                FIND_BY_WORKPLACE_SQL,
                Long::class.java,
                workplace.businessNo,
                workplace.name,
                workplace.businessNo,
                workplace.name,
            ).firstOrNull()
            ?.let { return it }
        // 마이페이지 등록분(gov_repository.py)과 같은 platform, 번호
        val id = upsert("NPS", workplace.key(), workplace.name)
        choose(id, workplace)
        return id
    }

    private fun upsert(
        platform: String,
        externalId: String,
        name: String,
    ): Long =
        checkNotNull(jdbcTemplate.queryForObject(UPSERT_PROFILE_SQL, Long::class.java, platform, externalId, name)) {
            "company profile not saved. externalId=$externalId"
        }

    private fun choose(
        id: Long,
        workplace: ChosenWorkplace,
    ) {
        jdbcTemplate.update(INSERT_CHOSEN_SQL, id, objectMapper.writeValueAsString(workplace), id)
    }
}
