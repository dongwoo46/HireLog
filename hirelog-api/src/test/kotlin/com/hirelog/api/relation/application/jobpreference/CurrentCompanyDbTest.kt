package com.hirelog.api.relation.application.jobpreference

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.common.exception.EntityNotFoundException
import com.hirelog.api.company.application.CompanyCorporationReader
import com.hirelog.api.company.application.CompanyDetailReader
import com.hirelog.api.company.application.CompanyDisclosureReader
import com.hirelog.api.company.application.CompanyPensionReader
import com.hirelog.api.company.application.CompanyVentureReader
import com.hirelog.api.company.application.WantedCompanyReader
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.view.CompanyNoMatchReason
import com.hirelog.api.company.application.view.CompanySourceStatus
import com.hirelog.api.company.domain.ChosenWorkplace
import com.hirelog.api.company.infra.persistence.jdbc.CompanyInfoJdbcQuery
import com.hirelog.api.relation.infra.persistence.jdbc.JobPreferenceJdbcStore
import com.hirelog.api.testinfra.PostgresJpaTestBase
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate

@DataJpaTest
@Import(
    CurrentCompanyDbTest.JsonConfig::class,
    CurrentCompanyService::class,
    JobPreferenceService::class,
    JobPreferenceJdbcStore::class,
    CompanyInfoJdbcQuery::class,
    CompanyDetailReader::class,
    WantedCompanyReader::class,
    CompanyPensionReader::class,
    CompanyCorporationReader::class,
    CompanyDisclosureReader::class,
    CompanyVentureReader::class,
)
@DisplayName("지금 회사 등록 DB 테스트")
class CurrentCompanyDbTest : PostgresJpaTestBase() {
    @TestConfiguration
    class JsonConfig {
        @Bean
        fun objectMapper(): ObjectMapper = jacksonObjectMapper()
    }

    @Autowired
    private lateinit var companies: CurrentCompanyService

    @Autowired
    private lateinit var preferences: JobPreferenceService

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    private var memberId = 0L

    @BeforeEach
    fun addMember() {
        memberId = insertMember("a")
    }

    private fun insertMember(name: String): Long =
        idOf(
            "INSERT INTO member (email, username, role, status, created_at, updated_at, version)" +
                " VALUES (?, ?, 'USER', 'ACTIVE', now(), now(), 0) RETURNING id",
            "$name@example.com",
            name,
        )

    private fun insertCompany(
        externalId: String,
        name: String = "예시회사",
    ): Long = idOf("INSERT INTO company_profile (platform, external_id, name) VALUES ('WANTED', ?, ?) RETURNING id", externalId, name)

    private fun addSource(
        companyId: Long,
        source: String,
        status: String,
        reason: String? = null,
    ) {
        jdbc.update(
            "INSERT INTO company_source_data (company_profile_id, source, status, payload, last_error, fetched_at)" +
                " VALUES (?, ?, ?, ?::jsonb, ?, now())",
            companyId,
            source,
            status,
            if (status == "FETCHED") "{}" else null,
            reason,
        )
    }

    private fun idOf(
        sql: String,
        vararg args: Any,
    ): Long = jdbc.queryForObject(sql, Long::class.java, *args)!!

    private fun register(formerName: String? = null) = companies.change(memberId, CurrentCompanyChoice.of(null, "77", formerName))

    private fun current(): CurrentCompanyView = companies.get(memberId)!!

    private fun statuses(): Map<CompanyDataSource, CompanySourceStatus> = current().sources.associate { it.source to it.status }

    @Test
    @DisplayName("등록한 회사는 모으기 전에는 번호만 있고, 수집되면 저절로 지금 회사가 된다")
    fun linksAfterCollected() {
        register(formerName = "옛회사")
        register(formerName = "옛회사")

        assertThat(current().companyProfileId).isNull()
        assertThat(current().externalId).isEqualTo("77")
        assertThat(current().formerName).isEqualTo("옛회사")
        assertThat(statuses().values).containsExactlyElementsOf(List(5) { CompanySourceStatus.PENDING })
        assertThat(preferences.get(memberId).currentCompanyProfileId).isNull()

        val companyId = insertCompany("77", "새회사")
        addSource(companyId, "WANTED", "FETCHED")
        addSource(companyId, "NPS", "NO_MATCH", "NO_EVIDENCE")

        assertThat(current().companyProfileId).isEqualTo(companyId)
        assertThat(current().name).isEqualTo("새회사")
        assertThat(statuses())
            .containsEntry(CompanyDataSource.WANTED, CompanySourceStatus.FETCHED)
            .containsEntry(CompanyDataSource.NPS, CompanySourceStatus.NO_MATCH)
            .containsEntry(CompanyDataSource.VENTURE, CompanySourceStatus.PENDING)
        assertThat(current().sources.first { it.source == CompanyDataSource.NPS }.reason).isEqualTo(CompanyNoMatchReason.NO_EVIDENCE)
        assertThat(preferences.get(memberId).currentCompanyProfileId).isEqualTo(companyId)
    }

    @Test
    @DisplayName("읽다가 실패한 회사와 원티드에 없는 회사는 이름 없이 상태만 보인다")
    fun showsWantedFailure() {
        register()
        addSource(insertCompany("77", ""), "WANTED", "PENDING", "timeout")
        assertThat(statuses()).containsEntry(CompanyDataSource.WANTED, CompanySourceStatus.FAILED)
        assertThat(current().name).isNull()
        assertThat(preferences.get(memberId).currentCompanyProfileId).isNull()

        jdbc.update("UPDATE company_source_data SET status = 'GONE'")
        assertThat(statuses().values).containsExactlyElementsOf(List(5) { CompanySourceStatus.NO_MATCH })
    }

    private fun pick(companyId: Long) = companies.change(memberId, CurrentCompanyChoice.of(companyId, null, null))

    @Test
    @DisplayName("목록에서 추가해 아직 원티드를 못 모은 회사는 행의 상태를 그대로 보인다")
    fun showsAddedCompanyWantedStatus() {
        val companyId = insertCompany("8")
        addSource(companyId, "CHOSEN", "FETCHED")
        pick(companyId)
        assertThat(statuses()).containsEntry(CompanyDataSource.WANTED, CompanySourceStatus.PENDING)

        addSource(companyId, "WANTED", "PENDING", "timeout")
        assertThat(statuses()).containsEntry(CompanyDataSource.WANTED, CompanySourceStatus.FAILED)

        jdbc.update("UPDATE company_source_data SET status = 'GONE' WHERE source = 'WANTED'")
        assertThat(statuses()).containsEntry(CompanyDataSource.WANTED, CompanySourceStatus.NO_MATCH)
    }

    @Test
    @DisplayName("모은 회사를 고르면 등록을 비우고, 등록하면 고른 회사를 비운다")
    fun keepsOneOfTwo() {
        val companyId = insertCompany("5")
        addSource(companyId, "WANTED", "FETCHED")
        register()
        companies.change(memberId, CurrentCompanyChoice.of(companyId, null, null))
        assertThat(current().companyProfileId).isEqualTo(companyId)
        assertThat(current().externalId).isNull()

        register()
        assertThat(current().companyProfileId).isNull()
        assertThat(current().externalId).isEqualTo("77")
        assertThatThrownBy { companies.change(memberId, CurrentCompanyChoice.of(999_999, null, null)) }
            .isInstanceOf(EntityNotFoundException::class.java)
    }

    @Test
    @DisplayName("내 기준을 저장해도 등록이 남고, 회사를 바꾸거나 지워도 내 기준이 남는다")
    fun keepsPreferenceApart() {
        preferences.save(memberId, JobPreference(skills = listOf("Kotlin")))
        register()
        assertThat(preferences.get(memberId).skills).containsExactly("Kotlin")
        preferences.save(memberId, JobPreference(skills = listOf("Java")))
        assertThat(current().externalId).isEqualTo("77")

        companies.clear(memberId)
        companies.clear(memberId)
        assertThat(companies.get(memberId)).isNull()
        assertThat(preferences.get(memberId).skills).containsExactly("Java")
    }

    private val workplace = ChosenWorkplace("(주)가나", "111111", "서울특별시 관악구 관악로")

    private fun choose() = companies.change(memberId, CurrentCompanyChoice.of(null, null, null, workplace))

    @Test
    @DisplayName("국민연금 사업장은 바로 이름이 보이고, 수집기가 만든 프로필에 저절로 이어진다")
    fun registersWorkplace() {
        choose()
        choose()

        assertThat(current().name).isEqualTo("(주)가나")
        assertThat(current().address).isEqualTo(workplace.address)
        assertThat(current().externalId).isNull()
        assertThat(current().companyProfileId).isNull()
        assertThat(statuses())
            .containsEntry(CompanyDataSource.WANTED, CompanySourceStatus.NO_MATCH)
            .containsEntry(CompanyDataSource.NPS, CompanySourceStatus.PENDING)

        val key = CurrentCompanyChoice.of(null, null, null, workplace).externalId
        val companyId =
            idOf("INSERT INTO company_profile (platform, external_id, name) VALUES ('NPS', ?, ?) RETURNING id", key!!, "(주)가나")
        addSource(companyId, "CHOSEN", "FETCHED")

        assertThat(current().companyProfileId).isEqualTo(companyId)
        assertThat(statuses())
            .containsEntry(CompanyDataSource.WANTED, CompanySourceStatus.NO_MATCH)
            .containsEntry(CompanyDataSource.NPS, CompanySourceStatus.PENDING)
        assertThat(preferences.get(memberId).currentCompanyProfileId).isEqualTo(companyId)
    }

    @Test
    @DisplayName("사업장 대신 원티드 주소로 다시 등록하면 사업장이 남지 않는다")
    fun replacesWorkplace() {
        choose()
        register()
        assertThat(current().address).isNull()
        assertThat(current().externalId).isEqualTo("77")

        choose()
        companies.clear(memberId)
        assertThat(companies.get(memberId)).isNull()
    }

    // devkit:test-change 사용자 결정 2026-12-30, 2026-12-31: 목록에 보이는 회사는 국민연금 등록분도 로그인 사용자에게 공개하고 고를 수 있음. 이전 기대는 거절
    @Test
    @DisplayName("국민연금으로만 등록된 회사도 지금 회사로 고르고, 원티드를 기다리지 않는다")
    fun picksPensionCompany() {
        val chosenId = idOf("INSERT INTO company_profile (platform, external_id, name) VALUES ('NPS', 'x', 'y') RETURNING id")
        addSource(chosenId, "CHOSEN", "FETCHED")

        pick(chosenId)

        assertThat(current().companyProfileId).isEqualTo(chosenId)
        assertThat(statuses()).containsEntry(CompanyDataSource.WANTED, CompanySourceStatus.NO_MATCH)
    }

    @Test
    @DisplayName("다른 회원에게는 보이지 않는다")
    fun hidesFromOthers() {
        register()
        assertThat(companies.get(insertMember("b"))).isNull()
    }

    @Test
    @DisplayName("고른 회사와 등록한 번호를 함께 두면 DB 가 막는다")
    fun guardsInDatabase() {
        val companyId = insertCompany("5")
        register()
        assertThatThrownBy { jdbc.update("UPDATE member_job_preference SET current_company_profile_id = ?", companyId) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }
}
