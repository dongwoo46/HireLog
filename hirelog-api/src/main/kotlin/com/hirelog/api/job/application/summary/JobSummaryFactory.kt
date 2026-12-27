package com.hirelog.api.job.application.summary

import com.hirelog.api.common.config.properties.LlmProperties
import com.hirelog.api.common.domain.LlmProvider
import com.hirelog.api.job.application.snapshot.port.JobSnapshotCommand
import com.hirelog.api.job.application.summary.view.JobSummaryInsightResult
import com.hirelog.api.job.application.summary.view.JobSummaryLlmResult
import com.hirelog.api.job.domain.model.JobSummary
import com.hirelog.api.job.domain.model.JobSummaryInsight
import org.springframework.stereotype.Component

/** 분석 결과를 저장할 JobSummary 로 조립 */
@Component
class JobSummaryFactory(
    private val llmProperties: LlmProperties,
    private val snapshotCommand: JobSnapshotCommand,
) {
    fun create(
        snapshotId: Long,
        target: JobSummaryTarget,
        result: JobSummaryLlmResult,
        sourceUrl: String?,
    ): JobSummary {
        val snapshot = checkNotNull(snapshotCommand.findById(snapshotId)) { "Snapshot not found. id=$snapshotId" }
        val withoutLlm = result.llmProvider == LlmProvider.NONE
        return JobSummary.create(
            jobSnapshotId = snapshotId,
            brandId = target.brand.id,
            brandName = target.brand.name,
            companyId = null,
            companyName = null,
            companyDomain = result.companyDomain,
            companySize = result.companySize,
            positionId = target.position.id,
            positionName = target.position.name,
            brandPositionId = target.brandPositionId,
            brandPositionName = target.title,
            positionCategoryId = target.position.category.id,
            positionCategoryName = target.position.category.name,
            careerType = result.careerType,
            careerYears = result.careerYears,
            summaryText = result.summary,
            responsibilities = result.responsibilities,
            requiredQualifications = result.requiredQualifications,
            preferredQualifications = result.preferredQualifications,
            techStack = result.techStack,
            recruitmentProcess = result.recruitmentProcess,
            benefits = result.benefits,
            additionalInfo = result.additionalInfo,
            insight = insightOf(result.insight),
            llmProvider = if (withoutLlm) LlmProvider.NONE else llmProperties.provider,
            llmModel = if (withoutLlm) LlmProvider.NONE.name else llmProperties.model,
            sourceUrl = sourceUrl,
            closedDate = snapshot.closedDate,
            conditions = result.conditions,
        )
    }

    private fun insightOf(insight: JobSummaryInsightResult): JobSummaryInsight =
        JobSummaryInsight.create(
            idealCandidate = insight.idealCandidate,
            mustHaveSignals = insight.mustHaveSignals,
            preparationFocus = insight.preparationFocus,
            transferableStrengthsAndGapPlan = insight.transferableStrengthsAndGapPlan,
            proofPointsAndMetrics = insight.proofPointsAndMetrics,
            storyAngles = insight.storyAngles,
            keyChallenges = insight.keyChallenges,
            technicalContext = insight.technicalContext,
            questionsToAsk = insight.questionsToAsk,
            considerations = insight.considerations,
        )
}
