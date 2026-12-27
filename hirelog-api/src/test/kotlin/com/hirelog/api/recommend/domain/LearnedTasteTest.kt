package com.hirelog.api.recommend.domain

import com.hirelog.api.job.domain.type.JobGroup
import com.hirelog.api.recommend.domain.RecommendCategory.DIRECTION
import com.hirelog.api.recommend.domain.RecommendCategory.FAME
import com.hirelog.api.recommend.domain.RecommendCategory.GROWTH
import com.hirelog.api.recommend.domain.RecommendCategory.PAY
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.within
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("별점에서 배운 취향 테스트")
class LearnedTasteTest {
    private fun taste(
        vararg shifts: Pair<RecommendCategory, Double>,
        ratings: Int = 40,
        isUsed: Boolean = true,
        intercept: Double = 3.0,
    ) = LearnedTaste(ratings, isUsed, shifts.toMap(), intercept, 4.0, null)

    @Test
    @DisplayName("정한 비중에 배운 만큼을 더해 100으로 맞춘다")
    fun adjustsWeights() {
        val adjusted = taste(PAY to 0.13, GROWTH to -0.05).adjust(RecommendWeights.DEFAULT)

        assertThat(adjusted.values[PAY]).isEqualTo(23)
        assertThat(adjusted.values[GROWTH]).isEqualTo(12)
        assertThat(adjusted.values.values.sum()).isBetween(97, 103)
    }

    @Test
    @DisplayName("배운 만큼을 빼도 정한 비중의 4분의 1은 남기고, 배운 것이 없거나 되돌렸으면 정한 비중 그대로다")
    fun keepsBounds() {
        val chosen = RecommendWeights(RecommendCategory.entries.associateWith { 1 })

        assertThat(taste(FAME to -0.5).adjust(chosen).values[FAME]).isEqualTo(2)
        val allLowered = RecommendCategory.entries.map { it to -1.0 }.toTypedArray()
        assertThat(taste(*allLowered).adjust(chosen).values.values).allMatch { it == 8 }
        assertThat(taste(FAME to 0.0).adjust(chosen)).isEqualTo(chosen)
        assertThat(taste(FAME to 0.5, isUsed = false).adjust(chosen)).isEqualTo(chosen)
    }

    @Test
    @DisplayName("비중을 0으로 바꾸면 앞서 배운 것이 있어도 바로 0이다")
    fun respectsZero() {
        val chosen = RecommendWeights(RecommendWeights.DEFAULT.values + (PAY to 0))

        assertThat(taste(PAY to 0.1).adjust(chosen).values[PAY]).isZero()
    }

    @Test
    @DisplayName("예상 별점은 평점 30건부터 내고, 되돌렸으면 처음 점수에 맞춘 식으로 낸다")
    fun expectsStars() {
        assertThat(taste().expectStars(0.75)).isCloseTo(4.0, within(1e-9))
        assertThat(taste(ratings = 29).expectStars(0.75)).isNull()
        assertThat(taste(isUsed = false).expectStars(0.75)).isCloseTo(4.0, within(1e-9))
    }

    @Test
    @DisplayName("예상 별점이 4보다 낮으면 위 5퍼센트여도 강추하지 않는다")
    fun requiresExpectedStars() {
        val postings =
            (1L..20L).map { PostingScore(it, JobGroup.DEVELOPMENT, true, mapOf(GROWTH to it / 20.0, DIRECTION to it / 20.0)) }
        val now = LocalDateTime.of(2026, 12, 27, 7, 40)

        fun levelOfBest(taste: LearnedTaste?) = RecommendationBoard(now, RecommendWeights.DEFAULT, postings, taste).levelOf(20)

        assertThat(levelOfBest(null)).isEqualTo(RecommendLevel.STRONG)
        assertThat(levelOfBest(taste(intercept = 3.5))).isEqualTo(RecommendLevel.STRONG)
        assertThat(levelOfBest(taste(intercept = 3.0))).isEqualTo(RecommendLevel.RECOMMENDED)
        assertThat(levelOfBest(taste(intercept = 3.0, isUsed = false))).isEqualTo(RecommendLevel.RECOMMENDED)
        assertThat(levelOfBest(taste(intercept = 3.0, ratings = 10))).isEqualTo(RecommendLevel.STRONG)
    }
}
