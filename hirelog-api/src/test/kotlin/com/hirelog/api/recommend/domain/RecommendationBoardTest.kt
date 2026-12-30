package com.hirelog.api.recommend.domain

import com.hirelog.api.job.domain.type.JobGroup
import com.hirelog.api.recommend.domain.RecommendCategory.DIRECTION
import com.hirelog.api.recommend.domain.RecommendCategory.GROWTH
import com.hirelog.api.recommend.domain.RecommendCategory.PAY
import com.hirelog.api.recommend.domain.RecommendCategory.STABILITY
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.assertj.core.api.Assertions.within
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("추천 순위표 테스트")
class RecommendationBoardTest {
    private val asOf = LocalDateTime.of(2026, 12, 27, 7, 40)

    private fun prediction(
        id: Long,
        vararg scores: Pair<RecommendCategory, Double>,
        group: JobGroup? = JobGroup.DEVELOPMENT,
        isOpen: Boolean = true,
    ) = PostingScore(id, group, isOpen, scores.toMap())

    private fun boardOf(
        predictions: List<PostingScore>,
        weights: RecommendWeights = RecommendWeights.DEFAULT,
    ) = RecommendationBoard(asOf, weights, predictions)

    private fun weights(vararg changed: Pair<RecommendCategory, Int>) =
        RecommendWeights(RecommendCategory.entries.associateWith { 0 } + changed)

    /** 번호가 클수록 성장과 방향성이 높은 공고 */
    private fun line(
        count: Int,
        group: JobGroup = JobGroup.DEVELOPMENT,
        firstId: Long = 1,
    ) = (0 until count).map { prediction(firstId + it, GROWTH to it / (count - 1.0), DIRECTION to it / (count - 1.0), group = group) }

    @Test
    @DisplayName("처음 비중의 합은 100이다")
    fun defaultsSumToHundred() {
        assertThat(
            RecommendWeights.DEFAULT.values.values
                .sum(),
        ).isEqualTo(100)
    }

    @Test
    @DisplayName("비중이 큰 카테고리가 종합을 더 움직이고, 비중을 바꾸면 순위가 바뀐다")
    fun weighsCategories() {
        val growing = prediction(1, GROWTH to 1.0, PAY to 0.0)
        val paying = prediction(2, GROWTH to 0.0, PAY to 1.0)

        val byDefault = boardOf(listOf(growing, paying))
        val byPay = boardOf(listOf(growing, paying), weights(GROWTH to 10, PAY to 30))

        assertThat(byDefault.totalOf(1)).isCloseTo(0.5 + (0.18 - 0.12) / 2, within(1e-9))
        assertThat(byDefault.keyOf(1, null)).isGreaterThan(byDefault.keyOf(2, null))
        assertThat(byPay.keyOf(2, null)).isGreaterThan(byPay.keyOf(1, null))
        assertThat(byPay.totalOf(2)).isCloseTo(0.75 * 0.5 - 0.25 * 0.5 + 0.5, within(1e-9))
    }

    @Test
    @DisplayName("모르는 카테고리는 종합을 올리지도 내리지도 않는다")
    fun ignoresUnknown() {
        val board = boardOf(listOf(prediction(1), prediction(2, STABILITY to 0.2), prediction(3, STABILITY to 0.8)))

        assertThat(board.totalOf(1)).isEqualTo(0.5)
        assertThat(board.totalOf(2)).isLessThan(0.5)
        assertThat(board.totalOf(3)).isGreaterThan(0.5)
        assertThat(board.effectsOf(board.find(1)!!)).isEmpty()
    }

    @Test
    @DisplayName("카테고리로 줄 세우면 그 카테고리를 모르는 공고는 뒤에, 계산하지 않은 공고는 맨 뒤에 둔다")
    fun ordersByCategory() {
        val board = boardOf(listOf(prediction(1, GROWTH to 1.0), prediction(2, PAY to 0.1), prediction(3, PAY to 0.9)))

        val order = listOf(9L, 1L, 2L, 3L).sortedByDescending { board.keyOf(it, PAY) }

        assertThat(order).containsExactly(3, 2, 1, 9)
    }

    @Test
    @DisplayName("개발과 기획에서 각각 위 5퍼센트를 강추, 20퍼센트를 추천으로 둔다")
    fun levelsPerGroup() {
        val board = boardOf(line(100) + line(40, JobGroup.PLANNING, firstId = 1001))

        val development = (1L..100L).mapNotNull { board.levelOf(it) }.groupingBy { it }.eachCount()
        val planning = (1001L..1040L).mapNotNull { board.levelOf(it) }.groupingBy { it }.eachCount()

        assertThat(development).isEqualTo(mapOf(RecommendLevel.STRONG to 5, RecommendLevel.RECOMMENDED to 15))
        assertThat(planning).isEqualTo(mapOf(RecommendLevel.STRONG to 2, RecommendLevel.RECOMMENDED to 6))
        assertThat(board.levelOf(100)).isEqualTo(RecommendLevel.STRONG)
        assertThat(board.levelOf(1)).isNull()
    }

    @Test
    @DisplayName("종합이 높아도 성장이나 방향성이 아래 절반이면 강추하지 않는다")
    fun requiresGrowthAndDirection() {
        val top = prediction(200, GROWTH to 0.4, DIRECTION to 1.0, PAY to 1.0)
        val unknown = prediction(201, GROWTH to 1.0, PAY to 1.0)
        val board = boardOf((1L..18L).map { prediction(it, GROWTH to 0.1) } + top + unknown, weights(DIRECTION to 1, PAY to 1, GROWTH to 1))

        assertThat(board.levelOf(200)).isEqualTo(RecommendLevel.RECOMMENDED)
        assertThat(boardOf(listOf(unknown)).levelOf(201)).isEqualTo(RecommendLevel.STRONG)
    }

    @Test
    @DisplayName("연차가 많이 모자란 공고는 점수를 크게 낮춰 맨 뒤에 두고 추천하지 않는다")
    fun sinksShortYears() {
        val top = prediction(200, GROWTH to 1.0, DIRECTION to 1.0, PAY to 1.0).copy(isShortOfYears = true)
        val board = boardOf(line(100) + top)

        assertThat(board.levelOf(200)).isNull()
        assertThat(board.totalOf(200)).isLessThan(0.2)
        assertThat(board.keyOf(200, null)).isLessThan((1L..100L).minOf { board.keyOf(it, null) })
    }

    @Test
    @DisplayName("카테고리로 줄 세워도 연차가 모자란 공고는 그 점수를 모르는 공고보다 뒤")
    fun sinksShortYearsInCategory() {
        val short = prediction(1, PAY to 1.0).copy(isShortOfYears = true)
        val board = boardOf(listOf(short, prediction(2, PAY to 0.0), prediction(3, GROWTH to 0.5)))

        assertThat(listOf(1L, 2L, 3L).sortedByDescending { board.keyOf(it, PAY) }).containsExactly(2L, 3L, 1L)
    }

    @Test
    @DisplayName("고른 단계의 공고 번호를 준다")
    fun findsIdsByLevel() {
        val board = boardOf(line(100))

        assertThat(board.idsAt(setOf(RecommendLevel.STRONG))).containsExactlyInAnyOrder(96, 97, 98, 99, 100)
        assertThat(board.idsAt(RecommendLevel.entries.toSet())).hasSize(20)
    }

    @Test
    @DisplayName("비중을 바꾸면 고른 단계의 공고가 바로 바뀐다")
    fun changesLevelsWithWeights() {
        val postings = (1L..20L).map { prediction(it, GROWTH to 0.5 + it / 100.0, PAY to 1 - it / 100.0) }
        val strong = setOf(RecommendLevel.STRONG)

        assertThat(boardOf(postings, weights(GROWTH to 30, PAY to 1)).idsAt(strong)).containsExactly(20)
        assertThat(boardOf(postings, weights(GROWTH to 1, PAY to 30)).idsAt(strong)).containsExactly(1)
    }

    @Test
    @DisplayName("아는 점수가 없으면 단계를 매기지 않고, 성장과 방향성을 모두 모르면 강추하지 않는다")
    fun skipsUnknown() {
        val empty = boardOf((1L..10L).map { prediction(it) })
        val onlyPay = boardOf(listOf(prediction(1, PAY to 1.0)))

        assertThat((1L..10L).mapNotNull(empty::levelOf)).isEmpty()
        assertThat(onlyPay.levelOf(1)).isEqualTo(RecommendLevel.RECOMMENDED)
    }

    @Test
    @DisplayName("마감 공고는 단계를 매기지 않고, 열린 공고의 자리도 차지하지 않는다")
    fun skipsClosed() {
        val closed = prediction(500, GROWTH to 1.0, DIRECTION to 1.0, isOpen = false)
        val board = boardOf(line(100) + closed)

        assertThat(board.levelOf(500)).isNull()
        assertThat((1L..100L).count { board.levelOf(it) == RecommendLevel.STRONG }).isEqualTo(5)
    }

    @Test
    @DisplayName("비중이 빠졌거나 범위를 벗어나거나 모두 0이면 거절한다")
    fun rejectsBrokenWeights() {
        val values = RecommendWeights.DEFAULT.values
        listOf(values - PAY, values + (PAY to -1), values + (PAY to 101), values.mapValues { 0 }).forEach { broken ->
            assertThatThrownBy { RecommendWeights(broken) }.isInstanceOf(IllegalArgumentException::class.java)
        }
    }
}
