package com.hirelog.api.job.application.crawl

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.summary.command.JobSummaryGenerateCommand
import com.hirelog.api.job.domain.model.PostingConditions
import com.hirelog.api.job.domain.type.CareerType
import com.hirelog.api.job.domain.type.JobSourceType
import com.hirelog.api.job.domain.type.RecruitmentPeriodType
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * 원티드 상세 원본(crawl_candidate.detail)을 공고 저장 명령으로 옮기는 변환기
 */
@Component
class WantedPostingMapper(
    private val objectMapper: ObjectMapper,
) {
    companion object {
        // 원티드가 «상한 없음» 을 나타내는 값
        private const val NO_YEAR_LIMIT = 100
    }

    data class WantedPosting(
        val externalId: String,
        val command: JobSummaryGenerateCommand,
        val jobTags: List<String>,
        val careerType: CareerType,
        val careerYears: String?,
        val conditions: PostingConditions,
    )

    fun map(
        detail: Map<String, Any?>,
        url: String,
        brandName: String,
        title: String,
    ): WantedPosting {
        val source = objectMapper.convertValue(detail, Detail::class.java)
        val payload = requireNotNull(source.payload) { "wanted payload is missing: $url" }
        val externalId = requireNotNull(payload.id) { "wanted posting id is missing: $url" }.toString()
        val closedDate = parseDate(payload.dueTime)

        val command =
            JobSummaryGenerateCommand(
                requestId = url,
                brandName = brandName,
                positionName = title,
                source = JobSourceType.URL,
                sourceUrl = url,
                canonicalMap = toSections(payload),
                recruitmentPeriodType = periodTypeOf(payload.dueTime, closedDate),
                openedDate = parseDate(payload.confirmTime),
                closedDate = closedDate,
                skills = source.techStack.orEmpty().map { it.name },
                occurredAt = System.currentTimeMillis(),
            )
        val (careerType, careerYears) = readCareer(payload.career)
        return WantedPosting(externalId, command, jobTagsOf(payload), careerType, careerYears, conditionsOf(payload, careerType))
    }

    private fun toSections(payload: Payload): Map<String, List<String>> =
        mapOf(
            "summary" to payload.intro,
            "responsibilities" to payload.mainTasks,
            "requirements" to payload.requirements,
            "preferred" to payload.preferredPoints,
            "benefits" to payload.benefits,
            "process" to payload.hireRounds,
        ).mapValues { (_, text) ->
            text
                .orEmpty()
                .lines()
                .map(String::trim)
                .filter(String::isNotEmpty)
        }.filterValues { it.isNotEmpty() }

    private fun jobTagsOf(payload: Payload): List<String> =
        payload.categoryTag
            ?.childTags
            .orEmpty()
            .mapNotNull { it.text }

    private fun readCareer(career: Career?): Pair<CareerType, String?> {
        if (career == null) return CareerType.UNKNOWN to null
        val type =
            when {
                career.isNewbie && career.isExpert -> CareerType.BOTH
                career.isNewbie -> CareerType.NEW
                career.isExpert -> CareerType.EXPERIENCED
                else -> CareerType.UNKNOWN
            }
        return type to careerYearsOf(type, career.annualFrom, career.annualTo)
    }

    private fun conditionsOf(
        payload: Payload,
        careerType: CareerType,
    ): PostingConditions {
        val (from, to) = yearRangeOf(careerType, payload.career)
        return PostingConditions(
            minYears = from?.toShort(),
            maxYears = to?.toShort(),
            location =
                listOfNotNull(payload.address?.location, payload.address?.district)
                    .map(String::trim)
                    .filter(String::isNotEmpty)
                    .joinToString(" ")
                    .take(PostingConditions.MAX_LOCATION_LENGTH)
                    .ifEmpty { null },
            isRemote = payload.isRemoteWork,
        )
    }

    /** 뒤가 앞보다 작거나 음수인 값은 모르는 것으로 봄 */
    private fun yearRangeOf(
        type: CareerType,
        career: Career?,
    ): Pair<Int?, Int?> {
        if (type == CareerType.NEW) return 0 to 0
        val from = career?.annualFrom?.takeIf { type != CareerType.UNKNOWN && it in 0 until NO_YEAR_LIMIT }
        return from to career?.annualTo?.takeIf { from != null && it in from until NO_YEAR_LIMIT }
    }

    private fun careerYearsOf(
        type: CareerType,
        from: Int?,
        to: Int?,
    ): String? =
        when {
            type == CareerType.NEW -> "신입"
            from == null || to == null -> null
            from == 0 && type == CareerType.BOTH -> if (to >= NO_YEAR_LIMIT) "신입 이상" else "신입~${to}년"
            to >= NO_YEAR_LIMIT -> "${from}년 이상"
            from == to -> "${from}년"
            else -> "$from~${to}년"
        }

    private fun periodTypeOf(
        rawDueTime: String?,
        closedDate: LocalDate?,
    ): RecruitmentPeriodType =
        when {
            closedDate != null -> RecruitmentPeriodType.FIXED
            rawDueTime.isNullOrBlank() -> RecruitmentPeriodType.OPEN_ENDED
            else -> RecruitmentPeriodType.UNKNOWN
        }

    // 시각이 붙은 값도 오므로 날짜 10자만 사용. 날짜 하나 때문에 공고를 잃지 않게 못 읽은 값은 비움(원문은 detail 에 있음)
    private fun parseDate(raw: String?): LocalDate? {
        if (raw.isNullOrBlank()) return null
        return try {
            LocalDate.parse(raw.take(10))
        } catch (e: DateTimeParseException) {
            log.warn("[WANTED_DATE_UNREADABLE] raw={}", raw, e)
            null
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class Detail(
        val payload: Payload? = null,
        @JsonProperty("tech_stack") val techStack: List<Tech>? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class Tech(
        val name: String,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class Payload(
        val id: Long? = null,
        val intro: String? = null,
        @JsonProperty("main_tasks") val mainTasks: String? = null,
        val requirements: String? = null,
        @JsonProperty("preferred_points") val preferredPoints: String? = null,
        val benefits: String? = null,
        @JsonProperty("hire_rounds") val hireRounds: String? = null,
        @JsonProperty("confirm_time") val confirmTime: String? = null,
        @JsonProperty("due_time") val dueTime: String? = null,
        @JsonProperty("category_tag") val categoryTag: CategoryTag? = null,
        val career: Career? = null,
        val address: Address? = null,
        @JsonProperty("is_remote_work") val isRemoteWork: Boolean? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class Address(
        val location: String? = null,
        val district: String? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class CategoryTag(
        @JsonProperty("child_tags") val childTags: List<JobTag>? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class JobTag(
        val text: String? = null,
    )

    @JsonIgnoreProperties(ignoreUnknown = true)
    private data class Career(
        @JsonProperty("annual_from") val annualFrom: Int? = null,
        @JsonProperty("annual_to") val annualTo: Int? = null,
        @JsonProperty("is_newbie") val isNewbie: Boolean = false,
        @JsonProperty("is_expert") val isExpert: Boolean = false,
    )
}
