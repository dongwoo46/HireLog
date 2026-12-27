package com.hirelog.api.job.domain.model

import com.hirelog.api.job.domain.type.CareerType
import java.time.LocalDate

/** 원문에서 옮긴 값. 원문을 다시 읽으면 바뀔 수 있는 칸만 */
data class PostingContent(
    val summaryText: String,
    val responsibilities: String,
    val requiredQualifications: String,
    val preferredQualifications: String?,
    val techStack: String?,
    val recruitmentProcess: String?,
    val benefits: String?,
    val additionalInfo: String?,
    val careerType: CareerType,
    val careerYears: String?,
    val closedDate: LocalDate?,
    val conditions: PostingConditions,
)
