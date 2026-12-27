package com.hirelog.api.job.application.summary

import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.company.application.view.CompanyMetricView
import com.hirelog.api.job.application.summary.query.JobSummarySearchItem
import com.hirelog.api.job.application.summary.query.JudgementBasis
import com.hirelog.api.job.domain.type.CompanyDomain
import com.hirelog.api.relation.application.jobpreference.JobPreference
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.time.LocalDateTime

@DisplayName("내 기준과 공고 견주기 테스트")
class JobJudgeTest {
    private fun item(
        tech: List<String>? = null,
        min: Int? = null,
        max: Int? = null,
    ) = JobSummarySearchItem(
        id = 1,
        brandName = "예시회사",
        brandPositionName = null,
        positionCategoryName = "",
        careerType = "BOTH",
        companyDomain = null,
        companySize = null,
        summaryText = "",
        techStackParsed = tech,
        createdAt = LocalDateTime.now(),
        minYears = min,
        maxYears = max,
    )

    private fun company(
        id: Long,
        domain: CompanyDomain? = null,
        vararg metrics: Pair<CompanyMetricType, Long>,
    ) = CompanyBriefView(id, "회사 $id", null, domain, metrics.map { CompanyMetricView(it.first, it.second, null, null) }, null, null)

    @ParameterizedTest
    @CsvSource(nullValues = ["-"], value = ["3,3,7,0", "2,3,7,-1", "9,3,7,2", "9,3,-,0", "3,-,-,-", "-,3,7,-", "0,0,0,0"])
    @DisplayName("연차가 맞으면 0, 모자라면 음수, 넘으면 양수이고 모르면 비운다")
    fun comparesYears(
        mine: Int?,
        min: Int?,
        max: Int?,
        gap: Int?,
    ) {
        val judgement = JobJudge(JobPreference(), mine, null).judge(item(min = min, max = max), null)
        assertThat(judgement.yearsGap).isEqualTo(gap)
    }

    @Test
    @DisplayName("회사에서 도메인을 읽지 못하면 공고에 적힌 도메인으로 본다")
    fun usesPostingDomain() {
        val preference = JobPreference(wantedDomains = setOf(CompanyDomain.FINTECH), avoidedDomains = setOf(CompanyDomain.GAME))
        val judge = JobJudge(preference, null, null)
        val posting = item().copy(companyDomain = "FINTECH")
        assertThat(judge.judge(posting, null).wantedDomain).isTrue()
        assertThat(judge.judge(posting, company(2)).wantedDomain).isTrue()
        assertThat(judge.judge(posting, company(2, CompanyDomain.GAME)).wantedDomain).isFalse()
        assertThat(judge.judge(item().copy(companyDomain = "UNKNOWN"), null).wantedDomain).isNull()
    }

    @Test
    @DisplayName("분류하지 못한 도메인(기타)은 모르는 값으로 본다")
    fun treatsOtherAsUnknown() {
        val judge = JobJudge(JobPreference(), null, null)
        val posting = item().copy(companyDomain = "OTHER")
        assertThat(judge.basisOf(posting, null).domain).isNull()
        assertThat(judge.basisOf(posting, company(2, CompanyDomain.GAME)).domain).isEqualTo(CompanyDomain.GAME)
    }

    @Test
    @DisplayName("기술은 대소문자를 가리지 않고 공고에 적힌 이름으로 보여준다")
    fun matchesSkills() {
        val judge = JobJudge(JobPreference(skills = listOf("kotlin", "Kafka")), null, null)
        assertThat(judge.judge(item(listOf("Kotlin", "AWS")), null).matchedSkills).containsExactly("Kotlin")
        assertThat(judge.judge(item(null), null).matchedSkills).isEmpty()
    }

    @Test
    @DisplayName("지금 회사와 연봉, 인원, 매출을 견준다")
    fun comparesCompanies() {
        val mine =
            company(
                1,
                null,
                CompanyMetricType.AVERAGE_SALARY to 50_000_000,
                CompanyMetricType.EMPLOYEES to 70,
                CompanyMetricType.SALES to 100,
            )
        val other =
            company(
                2,
                null,
                CompanyMetricType.AVERAGE_SALARY to 58_000_000,
                CompanyMetricType.EMPLOYEES to 412,
                CompanyMetricType.SALES to 50,
            )

        val judgement = JobJudge(JobPreference(), null, mine).judge(item(), other)
        assertThat(judgement.salaryDiff).isEqualTo(8_000_000)
        assertThat(judgement.employeesRatio).isEqualTo(5.9)
        assertThat(judgement.salesRatio).isEqualTo(0.5)

        val byBase = JobJudge(JobPreference(baseSalary = 60_000_000), null, mine).judge(item(), other)
        assertThat(byBase.salaryDiff).isEqualTo(-2_000_000)
    }

    @Test
    @DisplayName("추정 연봉, 0인 값, 지금 다니는 회사와는 견주지 않는다")
    fun skipsIncomparable() {
        val mine = company(1, null, CompanyMetricType.AVERAGE_SALARY to 50_000_000, CompanyMetricType.EMPLOYEES to 0)
        val judge = JobJudge(JobPreference(), null, mine)
        val estimated = company(2, null, CompanyMetricType.ESTIMATED_SALARY to 70_000_000, CompanyMetricType.EMPLOYEES to 10)
        assertThat(judge.judge(item(), estimated)).isEqualTo(judge.judge(item(), null))
        assertThat(judge.judge(item(), mine).salaryDiff).isNull()
    }

    @Test
    @DisplayName("견줄 때 쓴 도메인과 내 비교 연봉을 알려 주고, 지금 회사의 공고면 연봉은 비운다")
    fun tellsBasis() {
        val mine = company(1, null, CompanyMetricType.AVERAGE_SALARY to 50_000_000)
        val judge = JobJudge(JobPreference(), null, mine)
        val posting = item().copy(companyDomain = "FINTECH")

        assertThat(judge.basisOf(posting, null)).isEqualTo(JudgementBasis(CompanyDomain.FINTECH, 50_000_000))
        assertThat(judge.basisOf(posting, company(2, CompanyDomain.GAME)).domain).isEqualTo(CompanyDomain.GAME)
        assertThat(judge.basisOf(posting, mine).baseSalary).isNull()
        assertThat(JobJudge(JobPreference(baseSalary = 60), null, null).basisOf(item(), null)).isEqualTo(JudgementBasis(null, 60))
    }

    @Test
    @DisplayName("원하는 도메인과 피하고 싶은 도메인만 표시한다")
    fun readsDomain() {
        val preference = JobPreference(wantedDomains = setOf(CompanyDomain.FINTECH), avoidedDomains = setOf(CompanyDomain.GAME))
        val judge = JobJudge(preference, null, null)
        assertThat(judge.judge(item(), company(1, CompanyDomain.FINTECH)).wantedDomain).isTrue()
        assertThat(judge.judge(item(), company(1, CompanyDomain.GAME)).wantedDomain).isFalse()
        assertThat(judge.judge(item(), company(1, CompanyDomain.EDTECH)).wantedDomain).isNull()
        assertThat(judge.judge(item(), company(1)).wantedDomain).isNull()
    }
}
