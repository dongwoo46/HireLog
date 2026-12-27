package com.hirelog.api.relation.domain.model

import com.hirelog.api.relation.domain.type.ApplyIntent
import com.hirelog.api.relation.domain.type.RatingAspect
import com.hirelog.api.relation.domain.type.RatingReason
import com.hirelog.api.relation.domain.type.RatingSource
import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime

/** 회원이 공고에 매긴 평점 */
@Embeddable
data class JobRating(
    @Column(name = "fit_rating")
    val total: Short,
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "aspect_ratings", columnDefinition = "jsonb")
    val aspects: Map<RatingAspect, Int> = emptyMap(),
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "fit_reasons", columnDefinition = "jsonb")
    val reasons: Map<RatingAspect, List<RatingReason>> = emptyMap(),
    @Enumerated(EnumType.STRING)
    @Column(name = "apply_intent", length = 20)
    val applyIntent: ApplyIntent? = null,
    @Column(name = "fit_note", length = MAX_NOTE_LENGTH)
    val note: String? = null,
    @Enumerated(EnumType.STRING)
    @Column(name = "rating_source", length = 20)
    val source: RatingSource = RatingSource.DIRECT,
    @Column(name = "rated_at")
    val ratedAt: LocalDateTime = LocalDateTime.now(),
) {
    init {
        require(total in SCORES) { "total must be between 1 and 5" }
        require(aspects.values.all { it in SCORES }) { "aspect rating must be between 1 and 5" }
        require(aspects.keys.containsAll(reasons.keys)) { "reason needs an aspect rating" }
        require(reasons.all { (aspect, chosen) -> chosen.all { it.aspect == aspect } }) { "reason does not belong to the aspect" }
        require(note.orEmpty().length <= MAX_NOTE_LENGTH) { "note must be at most $MAX_NOTE_LENGTH characters" }
    }

    /** 시각만 다른 같은 평점인지 */
    fun hasSameContent(other: JobRating?): Boolean = other != null && copy(ratedAt = other.ratedAt) == other

    companion object {
        const val MAX_NOTE_LENGTH = 1000
        const val MIN_SCORE = 1
        const val MAX_SCORE = 5
        private val SCORES = MIN_SCORE..MAX_SCORE
    }
}
