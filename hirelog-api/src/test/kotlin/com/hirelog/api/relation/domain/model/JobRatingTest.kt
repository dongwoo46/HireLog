package com.hirelog.api.relation.domain.model

import com.hirelog.api.relation.domain.type.RatingAspect
import com.hirelog.api.relation.domain.type.RatingReason
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.LocalDateTime

@DisplayName("공고 평점 테스트")
class JobRatingTest {
    @ParameterizedTest
    @ValueSource(ints = [0, 6, -1])
    @DisplayName("1~5점이 아닌 총점과 항목 점수를 거부한다")
    fun rejectsOutOfRange(score: Int) {
        assertThatThrownBy { JobRating(total = score.toShort()) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { JobRating(total = 3, aspects = mapOf(RatingAspect.WORK to score)) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    @DisplayName("점수가 없는 항목이나 다른 항목의 이유를 거부한다")
    fun rejectsMisplacedReason() {
        val reason = listOf(RatingReason.BUILD_NEW)
        assertThatThrownBy { JobRating(total = 3, reasons = mapOf(RatingAspect.WORK to reason)) }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy {
            JobRating(total = 3, aspects = mapOf(RatingAspect.PAY to 3), reasons = mapOf(RatingAspect.PAY to reason))
        }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    @DisplayName("매긴 시각만 다르면 같은 평점으로 본다")
    fun ignoresRatedAt() {
        val rating = JobRating(total = 3, ratedAt = LocalDateTime.of(2026, 12, 1, 0, 0))
        assertThat(rating.hasSameContent(JobRating(total = 3))).isTrue()
        assertThat(rating.hasSameContent(JobRating(total = 4))).isFalse()
        assertThat(rating.hasSameContent(null)).isFalse()
    }
}
