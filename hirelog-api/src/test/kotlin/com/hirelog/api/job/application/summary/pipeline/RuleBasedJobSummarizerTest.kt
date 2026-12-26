package com.hirelog.api.job.application.summary.pipeline

import com.hirelog.api.common.domain.LlmProvider
import com.hirelog.api.job.application.summary.command.JobSummaryGenerateCommand
import com.hirelog.api.job.domain.type.CareerType
import com.hirelog.api.job.domain.type.JobSourceType
import com.hirelog.api.job.domain.type.RecruitmentPeriodType
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("RuleBasedJobSummarizer 테스트")
class RuleBasedJobSummarizerTest {

    private val summarizer = RuleBasedJobSummarizer()

    private fun command(
        requirements: List<String> = listOf("Kotlin 경험"),
        sections: Map<String, List<String>> = emptyMap(),
        skills: List<String> = emptyList()
    ) = JobSummaryGenerateCommand(
        requestId = "req",
        brandName = "예시회사",
        positionName = "백엔드 개발자",
        source = JobSourceType.TEXT,
        sourceUrl = null,
        canonicalMap = mapOf(
            "responsibilities" to listOf("API 개발", "운영"),
            "requirements" to requirements
        ) + sections,
        recruitmentPeriodType = RecruitmentPeriodType.UNKNOWN,
        openedDate = null,
        closedDate = null,
        skills = skills,
        occurredAt = 0L
    )

    @Test
    @DisplayName("본문을 바꾸지 않고 구역별로 옮긴다")
    fun copiesSections() {
        val result = summarizer.summarize(
            command(
                sections = mapOf(
                    "preferred" to listOf("Kafka 경험"),
                    "summary" to listOf("팀 소개"),
                    "process" to listOf("서류 → 면접"),
                    "benefits" to listOf("재택근무", "식대"),
                    "tech_stack" to listOf("Kotlin, Kafka 를 씁니다"),
                    "etc" to listOf("서울 강남구")
                ),
                skills = listOf("kotlin", "kafka")
            )
        )

        assertThat(result.llmProvider).isEqualTo(LlmProvider.NONE)
        assertThat(result.brandName).isEqualTo("예시회사")
        assertThat(result.positionName).isEqualTo("Backend Engineer")
        assertThat(result.responsibilities).isEqualTo("API 개발\n운영")
        assertThat(result.requiredQualifications).isEqualTo("Kotlin 경험")
        assertThat(result.preferredQualifications).isEqualTo("Kafka 경험")
        assertThat(result.benefits).isEqualTo("재택근무\n식대")
        assertThat(result.additionalInfo).isEqualTo("Kotlin, Kafka 를 씁니다\n서울 강남구")
        assertThat(result.summary).isEqualTo("팀 소개")
        assertThat(result.recruitmentProcess).isEqualTo("서류 → 면접")
        assertThat(result.techStack).isEqualTo("kotlin, kafka")
    }

    @Test
    @DisplayName("없는 구역은 다른 값으로 채우지 않는다")
    fun leavesMissingSectionsEmpty() {
        val result = summarizer.summarize(command())

        assertThat(result.summary).isEmpty()
        assertThat(result.preferredQualifications).isNull()
        assertThat(result.techStack).isNull()
        assertThat(result.recruitmentProcess).isNull()
        assertThat(result.insight.idealCandidate).isNull()
    }

    @Test
    @DisplayName("채용 절차는 recruitment_process 와 process 를 모두 옮긴다")
    fun mergesProcessSections() {
        val result = summarizer.summarize(
            command(sections = mapOf("recruitment_process" to listOf("면접 2회"), "process" to listOf("서류 접수")))
        )

        assertThat(result.recruitmentProcess).isEqualTo("면접 2회\n서류 접수")
    }

    @ParameterizedTest(name = "{0} → {1}, {2}")
    @CsvSource(
        "경력 3년 이상이신 분, EXPERIENCED, 3년 이상",
        "3~7년의 개발 경험, EXPERIENCED, 3~7년",
        "신입 지원 가능, NEW, 신입",
        "신입 또는 경력 5년 이하, BOTH, ",
        "경력 무관, BOTH, ",
        "성실하신 분, UNKNOWN, "
    )
    fun readsCareer(line: String, type: CareerType, years: String?) {
        val result = summarizer.summarize(command(requirements = listOf(line)))

        assertThat(result.careerType).isEqualTo(type)
        assertThat(result.careerYears).isEqualTo(years)
    }

    @Test
    @DisplayName("기술 목록이 컬럼 길이를 넘으면 이름 단위로 자른다")
    fun limitsTechStack() {
        val skills = (1..200).map { "technology-$it" }

        val techStack = summarizer.summarize(command(skills = skills)).techStack!!

        assertThat(techStack.length).isLessThanOrEqualTo(1000)
        assertThat(skills).contains(techStack.substringAfterLast(", "))
    }

    @Test
    @DisplayName("주요 업무나 자격 요건이 없으면 저장하지 않고 실패한다")
    fun failsWithoutRequiredSection() {
        assertThatThrownBy { summarizer.summarize(command(requirements = emptyList())) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("requirements")
    }
}
