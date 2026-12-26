package com.hirelog.api.job.application.summary.pipeline

import com.hirelog.api.common.domain.LlmProvider
import com.hirelog.api.job.application.summary.command.JobSummaryGenerateCommand
import com.hirelog.api.job.application.summary.view.JobSummaryInsightResult
import com.hirelog.api.job.application.summary.view.JobSummaryLlmResult
import com.hirelog.api.job.domain.type.CareerType
import com.hirelog.api.job.domain.type.CompanyDomain
import com.hirelog.api.job.domain.type.CompanySize
import org.springframework.stereotype.Service

/**
 * LLM 없이 구역별 본문을 저장 형태로 옮기는 변환기
 *
 * 원문을 줄이거나 고치지 않음. 본문에 없는 값은 비움
 */
@Service
class RuleBasedJobSummarizer {

    companion object {
        // job_summary.tech_stack VARCHAR(1000)
        private const val MAX_TECH_STACK_LENGTH = 1000
        private const val SEPARATOR = ", "

        private val YEAR_RANGE = Regex("""(\d{1,2})\s*년?\s*[~\-–]\s*(\d{1,2})\s*년""")
        private val MIN_YEARS = Regex("""(\d{1,2})\s*년\s*(차\s*)?이상""")
        private val ANY_CAREER = Regex("""(경력|연차)\s*무관""")

        private val EMPTY_INSIGHT = JobSummaryInsightResult(
            idealCandidate = null, mustHaveSignals = null, preparationFocus = null,
            transferableStrengthsAndGapPlan = null, proofPointsAndMetrics = null,
            storyAngles = null, keyChallenges = null, technicalContext = null,
            questionsToAsk = null, considerations = null
        )
    }

    fun summarize(command: JobSummaryGenerateCommand): JobSummaryLlmResult {
        val sections = command.canonicalMap
        val requirements = requireSection(sections, "requirements")
        val (careerType, careerYears) = readCareer("${command.positionName}\n$requirements")

        return JobSummaryLlmResult(
            llmProvider = LlmProvider.NONE,
            brandName = command.brandName,
            positionName = PositionClassifier.classify(listOf(command.positionName)),
            companyCandidate = null,
            companyDomain = CompanyDomain.OTHER,
            companySize = CompanySize.UNKNOWN,
            careerType = careerType,
            careerYears = careerYears,
            summary = joinSections(sections, "summary").orEmpty(),
            responsibilities = requireSection(sections, "responsibilities"),
            requiredQualifications = requirements,
            preferredQualifications = joinSections(sections, "preferred"),
            techStack = joinTechStack(command.skills),
            recruitmentProcess = joinSections(sections, "recruitment_process", "process"),
            benefits = joinSections(sections, "benefits"),
            additionalInfo = joinSections(sections, "tech_stack", "etc"),
            insight = EMPTY_INSIGHT
        )
    }

    private fun requireSection(sections: Map<String, List<String>>, key: String): String =
        requireNotNull(joinSections(sections, key)) { "section is empty: $key" }

    private fun joinSections(sections: Map<String, List<String>>, vararg keys: String): String? =
        keys.flatMap { sections[it].orEmpty() }
            .filter { it.isNotBlank() }
            .joinToString("\n")
            .ifEmpty { null }

    private fun joinTechStack(skills: List<String>): String? {
        var length = 0
        return skills.filter { it.isNotBlank() }
            .takeWhile { skill ->
                length += skill.length + SEPARATOR.length
                length - SEPARATOR.length <= MAX_TECH_STACK_LENGTH
            }
            .joinToString(SEPARATOR)
            .ifEmpty { null }
    }

    private fun readCareer(text: String): Pair<CareerType, String?> {
        if (ANY_CAREER.containsMatchIn(text)) return CareerType.BOTH to null

        val years = YEAR_RANGE.find(text)?.let { "${it.groupValues[1]}~${it.groupValues[2]}년" }
            ?: MIN_YEARS.find(text)?.let { "${it.groupValues[1]}년 이상" }
        val newcomer = "신입" in text
        val experienced = years != null || "경력" in text

        return when {
            newcomer && experienced -> CareerType.BOTH to years
            newcomer -> CareerType.NEW to "신입"
            experienced -> CareerType.EXPERIENCED to years
            else -> CareerType.UNKNOWN to null
        }
    }
}
