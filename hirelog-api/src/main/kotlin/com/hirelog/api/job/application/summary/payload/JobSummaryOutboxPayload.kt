package com.hirelog.api.job.application.summary.payload

import com.hirelog.api.job.domain.model.JobSummary
import java.time.format.DateTimeFormatter

/**
 * JobSummary Outbox 메시지 계약 DTO
 *
 * 용도:
 * - OutboxEvent.payload에 JSON 직렬화되어 저장
 * - Debezium CDC → Kafka 흐름에서 사용
 *
 * 설계 원칙:
 * - 모든 필드는 직렬화 친화적 타입 (String, Long, List<String>)
 * - LocalDateTime → ISO-8601 String 변환
 * - Domain 타입 직접 노출 금지
 */
data class JobSummaryOutboxPayload(
    val id: Long,
    val jobSnapshotId: Long,
    val brandId: Long,
    val brandName: String,
    val companyId: Long?,
    val companyName: String?,
    val companyDomain: String?,
    val companySize: String?,
    val positionId: Long,
    val positionName: String,
    val brandPositionId: Long?,
    val brandPositionName: String?,
    val positionCategoryId: Long,
    val positionCategoryName: String,
    val careerType: String,
    val careerYears: String?,
    val summaryText: String,
    val responsibilities: String,
    val requiredQualifications: String,
    val preferredQualifications: String?,
    val techStack: String?,
    val techStackParsed: List<String>?,
    val recruitmentProcess: String?,
    // === Insight 필드 ===
    val idealCandidate: String?,
    val mustHaveSignals: String?,
    val preparationFocus: String?,
    val transferableStrengthsAndGapPlan: String?,
    val proofPointsAndMetrics: String?,
    val storyAngles: String?,
    val keyChallenges: String?,
    val technicalContext: String?,
    val questionsToAsk: String?,
    val considerations: String?,
    // ISO-8601 형식
    val createdAt: String,
    // 배포 전에 쌓인 메시지에는 없음. OPEN 으로 메우면 마감일을 잃은 채 색인됨
    val postingStatus: String? = null,
    val closedDate: String? = null,
    val minYears: Int? = null,
    val maxYears: Int? = null,
    val location: String? = null,
    val isRemote: Boolean? = null,
    // 배포 전에 쌓인 메시지에는 없음. 낮거나 없으면 다음 시작 때 JobSummaryPostingFieldsBackfill 이 채움
    val indexVersion: Int? = null,
) {
    companion object {
        /** 색인에 필드를 더할 때 1씩 올림 */
        const val INDEX_VERSION = 2

        private val ISO_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME

        /**
         * JobSummary → OutboxPayload 변환
         *
         * 변환 규칙:
         * - Enum → name (String)
         * - LocalDateTime → ISO-8601 String
         */
        fun from(entity: JobSummary): JobSummaryOutboxPayload =
            JobSummaryOutboxPayload(
                id = entity.id,
                jobSnapshotId = entity.jobSnapshotId,
                brandId = entity.brandId,
                brandName = entity.brandName,
                companyId = entity.companyId,
                companyName = entity.companyName,
                companyDomain = entity.companyDomain.name,
                companySize = entity.companySize.name,
                positionId = entity.positionId,
                positionName = entity.positionName,
                brandPositionId = entity.brandPositionId,
                brandPositionName = entity.brandPositionName,
                positionCategoryId = entity.positionCategoryId,
                positionCategoryName = entity.positionCategoryName,
                careerType = entity.careerType.name,
                careerYears = entity.careerYears,
                summaryText = entity.summaryText,
                responsibilities = entity.responsibilities,
                requiredQualifications = entity.requiredQualifications,
                preferredQualifications = entity.preferredQualifications,
                techStack = entity.techStack,
                techStackParsed = parseTechStack(entity.techStack),
                recruitmentProcess = entity.recruitmentProcess,
                // Insight
                idealCandidate = entity.insight.idealCandidate,
                mustHaveSignals = entity.insight.mustHaveSignals,
                preparationFocus = entity.insight.preparationFocus,
                transferableStrengthsAndGapPlan = entity.insight.transferableStrengthsAndGapPlan,
                proofPointsAndMetrics = entity.insight.proofPointsAndMetrics,
                storyAngles = entity.insight.storyAngles,
                keyChallenges = entity.insight.keyChallenges,
                technicalContext = entity.insight.technicalContext,
                questionsToAsk = entity.insight.questionsToAsk,
                considerations = entity.insight.considerations,
                createdAt = entity.createdAt.format(ISO_FORMATTER),
                postingStatus = entity.postingStatus.name,
                closedDate = entity.closedDate?.toString(),
                minYears = entity.conditions.minYears?.toInt(),
                maxYears = entity.conditions.maxYears?.toInt(),
                location = entity.conditions.location,
                isRemote = entity.conditions.isRemote,
                indexVersion = INDEX_VERSION,
            )

        private fun parseTechStack(techStack: String?): List<String>? {
            if (techStack.isNullOrBlank()) return null

            val parsed =
                techStack
                    .split(",")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }

            if (parsed.size == 1 && parsed[0] == techStack.trim()) {
                return null
            }

            return parsed.ifEmpty { null }
        }
    }
}
