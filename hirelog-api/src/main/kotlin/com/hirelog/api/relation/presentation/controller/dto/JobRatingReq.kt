package com.hirelog.api.relation.presentation.controller.dto

import com.hirelog.api.relation.domain.model.JobRating
import com.hirelog.api.relation.domain.type.ApplyIntent
import com.hirelog.api.relation.domain.type.RatingAspect
import com.hirelog.api.relation.domain.type.RatingReason
import com.hirelog.api.relation.domain.type.RatingSource

data class JobRatingReq(
    val total: Short,
    val aspects: Map<RatingAspect, Int> = emptyMap(),
    val reasons: Map<RatingAspect, List<RatingReason>> = emptyMap(),
    val applyIntent: ApplyIntent? = null,
    val note: String? = null,
    val source: RatingSource = RatingSource.DIRECT,
) {
    fun toRating() =
        JobRating(
            total = total,
            aspects = aspects,
            reasons = reasons.mapValues { it.value.distinct() }.filterValues { it.isNotEmpty() },
            applyIntent = applyIntent,
            note = note?.trim()?.takeIf { it.isNotEmpty() },
            source = source,
        )
}
