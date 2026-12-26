package com.hirelog.api.job.application.crawl

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.hirelog.api.job.domain.type.CareerType
import com.hirelog.api.job.domain.type.JobSourceType
import com.hirelog.api.job.domain.type.RecruitmentPeriodType
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.time.LocalDate

@DisplayName("WantedPostingMapper 테스트")
class WantedPostingMapperTest {

    private val objectMapper = jacksonObjectMapper()
    private val mapper = WantedPostingMapper(objectMapper)
    private val url = "https://www.wanted.co.kr/wd/404345"

    private fun detail(): Map<String, Any?> =
        objectMapper.readValue(javaClass.getResource("/crawl/wanted_detail.json")!!)

    private fun detailWith(change: Pair<String, Any?>): Map<String, Any?> {
        @Suppress("UNCHECKED_CAST")
        val payload = detail()["payload"] as Map<String, Any?>
        return detail() + ("payload" to payload + change)
    }

    @Test
    @DisplayName("원티드 원본의 본문, 날짜, 기술을 빠짐없이 옮긴다")
    fun mapsPosting() {
        val posting = mapper.map(detail(), url, "예시회사", "AI 전환 전략가 (Echo FDE)")
        val command = posting.command

        assertThat(command.source).isEqualTo(JobSourceType.URL)
        assertThat(command.sourceUrl).isEqualTo(url)
        assertThat(command.canonicalMap["responsibilities"]).containsExactly("주요 업무 1", "• 주요 업무 2")
        assertThat(command.canonicalMap["requirements"]).containsExactly("• 요건 1", "• 요건 2")
        assertThat(command.canonicalMap["preferred"]).containsExactly("• 우대 1")
        assertThat(command.canonicalMap["summary"]).containsExactly("함께할 분을 찾습니다.", "현장에서 일합니다.")
        assertThat(command.canonicalMap["benefits"]).containsExactly("재택근무")
        assertThat(command.canonicalMap).doesNotContainKey("process")
        assertThat(command.openedDate).isEqualTo(LocalDate.of(2026, 12, 21))
        assertThat(command.recruitmentPeriodType).isEqualTo(RecruitmentPeriodType.OPEN_ENDED)
        assertThat(command.skills).containsExactly("kafka", "python")
        assertThat(posting.jobTags).containsExactly("PM·PO", "서비스 기획자", "AX 컨설턴트")
        assertThat(posting.careerType).isEqualTo(CareerType.EXPERIENCED)
        assertThat(posting.careerYears).isEqualTo("5년 이상")
    }

    @Test
    @DisplayName("마감일이 있으면 기간 채용으로 저장한다")
    fun mapsDueDate() {
        val command = mapper.map(detailWith("due_time" to "2027-01-10"), url, "예시회사", "백엔드").command

        assertThat(command.closedDate).isEqualTo(LocalDate.of(2027, 1, 10))
        assertThat(command.recruitmentPeriodType).isEqualTo(RecruitmentPeriodType.FIXED)
    }

    @ParameterizedTest(name = "마감일 {0}")
    @ValueSource(strings = ["상시채용", "2026-02-30"])
    @DisplayName("마감일을 읽을 수 없어도 공고를 버리지 않고 기간을 모름으로 저장한다")
    fun keepsPostingWithUnreadableDueDate(raw: String) {
        val command = mapper.map(detailWith("due_time" to raw), url, "예시회사", "백엔드").command

        assertThat(command.closedDate).isNull()
        assertThat(command.recruitmentPeriodType).isEqualTo(RecruitmentPeriodType.UNKNOWN)
    }

    @Test
    @DisplayName("게시일을 읽을 수 없어도 공고를 버리지 않는다")
    fun keepsPostingWithUnreadableOpenedDate() {
        val command = mapper.map(detailWith("confirm_time" to "미정"), url, "예시회사", "백엔드").command

        assertThat(command.openedDate).isNull()
    }

    @ParameterizedTest(name = "{0}~{1} 신입={2} 경력={3} → {4}, {5}")
    @CsvSource(
        "0, 100, true, true, BOTH, 신입 이상",
        "0, 5, true, true, BOTH, 신입~5년",
        "3, 7, false, true, EXPERIENCED, 3~7년",
        "3, 100, false, true, EXPERIENCED, 3년 이상",
        "4, 4, false, true, EXPERIENCED, 4년",
        "0, 0, true, false, NEW, 신입"
    )
    fun mapsCareer(from: Int, to: Int, newbie: Boolean, expert: Boolean, type: CareerType, years: String) {
        val career = mapOf("annual_from" to from, "annual_to" to to, "is_newbie" to newbie, "is_expert" to expert)

        val posting = mapper.map(detailWith("career" to career), url, "예시회사", "백엔드")

        assertThat(posting.careerType).isEqualTo(type)
        assertThat(posting.careerYears).isEqualTo(years)
    }

    @Test
    @DisplayName("경력 정보가 없으면 비워 둔다")
    fun mapsMissingCareer() {
        val posting = mapper.map(detailWith("career" to null), url, "예시회사", "백엔드")

        assertThat(posting.careerType).isEqualTo(CareerType.UNKNOWN)
        assertThat(posting.careerYears).isNull()
    }

    @Test
    @DisplayName("payload 가 없는 원본은 실패로 알린다")
    fun failsWithoutPayload() {
        assertThatThrownBy { mapper.map(mapOf("skill_tags" to emptyList<String>()), url, "예시회사", "백엔드") }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
