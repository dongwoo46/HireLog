package com.hirelog.api.job.application.summary

import com.hirelog.api.common.exception.InvalidCursorException
import com.hirelog.api.incident.application.port.PipelineRunQuery
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.job.application.summary.port.JobSearchPort
import com.hirelog.api.job.application.summary.query.JobSummarySearchItem
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery.SortBy
import com.hirelog.api.job.application.summary.query.JobSummarySearchResult
import com.hirelog.api.job.application.summary.query.SearchCursor
import com.hirelog.api.job.domain.type.JobGroup
import com.hirelog.api.job.domain.type.PostingStatus
import com.hirelog.api.recommend.application.ranking.RecommendationReader
import com.hirelog.api.recommend.application.ranking.port.RecommendationStore
import com.hirelog.api.recommend.domain.LearnedTaste
import com.hirelog.api.recommend.domain.PostingReason
import com.hirelog.api.recommend.domain.PostingScore
import com.hirelog.api.recommend.domain.RecommendCategory
import com.hirelog.api.recommend.domain.RecommendLevel
import com.hirelog.api.recommend.domain.RecommendWeights
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("추천순 목록 테스트")
class RecommendedPostingReaderTest {
    /** 시각마다 남긴 점수. 실제 저장소처럼 그 시각까지의 마지막 값을 돌려줌 */
    private class MemoryStore : RecommendationStore {
        val rows = mutableListOf<Triple<LocalDateTime, Long, Double>>()
        val tastes = mutableListOf<Pair<LocalDateTime, LearnedTaste>>()
        private var weights: RecommendWeights? = null

        override fun findLatestTime(memberId: Long) = (rows.map { it.first } + tastes.map { it.first }).maxOrNull()

        override fun findTaste(
            memberId: Long,
            asOf: LocalDateTime,
        ) = tastes.filter { it.first <= asOf }.maxByOrNull { it.first }?.second

        override fun findScores(
            memberId: Long,
            asOf: LocalDateTime,
        ) = rows.filter { it.first <= asOf }.sortedBy { it.first }.associate { it.second to it.third }.map { (id, growth) ->
            PostingScore(id, JobGroup.DEVELOPMENT, true, mapOf(RecommendCategory.GROWTH to growth))
        }

        override fun findReasons(
            memberId: Long,
            asOf: LocalDateTime,
            jobSummaryIds: Collection<Long>,
        ) = emptyMap<Long, PostingReason>()

        override fun findWeights(memberId: Long) = weights

        override fun saveWeights(
            memberId: Long,
            weights: RecommendWeights,
        ) {
            this.weights = weights
        }
    }

    private val store = MemoryStore()
    private val searchPort = mockk<JobSearchPort>()
    private val cardReader = mockk<JobCardReader>()
    private val runs = mockk<PipelineRunQuery> { every { findLastSucceeded(any()) } returns null }
    private val reader = RecommendedPostingReader(searchPort, RecommendationReader(store, runs), cardReader)
    private val open = (1L..1000L).toMutableSet()
    private val first = LocalDateTime.of(2026, 12, 27, 7, 40, 0, 123_456_000)
    private val query = JobSummarySearchQuery(sortBy = SortBy.RECOMMENDED, size = 12)

    private fun item(id: Long) = JobSummarySearchItem(id, "회사", null, "", "BOTH", null, null, "", null, LocalDateTime.now())

    @BeforeEach
    fun setUp() {
        every { searchPort.findIds(match { it.postingStatus == PostingStatus.OPEN && it.cursor == null }) } answers { open.toList() }
        every { searchPort.search(any()) } answers {
            val ids = firstArg<JobSummarySearchQuery>().postingIds.include!!
            JobSummarySearchResult(ids.sorted().map(::item), ids.size, false, null)
        }
        every { cardReader.attach(any(), 7, any()) } answers { firstArg() }
        // 번호가 클수록 점수가 높고, 951번부터는 아직 계산하지 않음
        (1L..950L).forEach { store.rows += Triple(first, it, it / 1000.0) }
    }

    private fun readAll(
        query: JobSummarySearchQuery = this.query,
        betweenPages: (Int) -> Unit = {},
    ): List<Long> {
        val ids = mutableListOf<Long>()
        var cursor: String? = null
        var page = 0
        do {
            val result = reader.search(query.copy(cursor = cursor), 7)
            ids += result.items.map { it.id }
            cursor = result.nextCursor
            betweenPages(page++)
        } while (result.hasNext)
        return ids
    }

    @Test
    @DisplayName("공고가 800건을 넘어도 끝까지 점수 순서로 나오고, 계산하지 않은 공고는 맨 뒤에 새 것부터 나온다")
    fun readsEveryPosting() {
        assertThat(readAll()).isEqualTo((950L downTo 1L).toList().let { scored -> (1000L downTo 951L).toList().let { scored + it } })
    }

    @Test
    @DisplayName("내리는 도중 점수가 다시 계산되고 비중이 바뀌어도 같은 공고가 두 번 나오거나 빠지지 않는다")
    fun keepsOrderWhileScrolling() {
        val before = readAll()

        val during =
            readAll { page ->
                if (page == 1) {
                    (1L..1000L).forEach { store.rows += Triple(first.plusHours(1), it, 1 - it / 1000.0) }
                    store.saveWeights(7, RecommendWeights(RecommendCategory.entries.associateWith { 1 }))
                }
            }

        assertThat(during).isEqualTo(before)
        assertThat(readAll()).isNotEqualTo(before)
    }

    @Test
    @DisplayName("강추만 골라 끝까지 내려도 도중에 다시 계산된 순위와 상관없이 한 번씩만 나온다")
    fun filtersByLevel() {
        val strong = query.copy(recommendLevels = setOf(RecommendLevel.STRONG))

        val ids =
            readAll(strong) { page ->
                if (page == 1) (1L..1000L).forEach { store.rows += Triple(first.plusHours(1), it, 1 - it / 1000.0) }
            }

        // 점수가 있는 950건의 위 5퍼센트
        assertThat(ids).isEqualTo((950L downTo 903L).toList())
        assertThat(readAll(strong).first()).isEqualTo(1L)
    }

    @Test
    @DisplayName("내리는 도중 공고가 마감되거나 새로 생겨도 나머지는 한 번씩만 나온다")
    fun survivesClosedPosting() {
        val ids =
            readAll { page ->
                if (page == 0) {
                    open -= setOf(949L, 930L)
                    open += 1001L
                }
            }

        assertThat(ids).doesNotHaveDuplicates().doesNotContain(930L)
        assertThat(ids).containsAll((1L..929L).toList())
    }

    @Test
    @DisplayName("점수나 비중이 바뀌면 다음 쪽에서 알려 준다")
    fun tellsNewRanking() {
        val page = reader.search(query, 7)
        assertThat(page.ranking!!.computedAt).isEqualTo(first)
        assertThat(page.ranking!!.isOutdated).isFalse()
        val next = query.copy(cursor = page.nextCursor)
        assertThat(reader.search(next, 7).ranking!!.isOutdated).isFalse()

        store.saveWeights(7, RecommendWeights(RecommendCategory.entries.associateWith { 1 }))
        assertThat(reader.search(next, 7).ranking!!.isOutdated).isTrue()
    }

    @Test
    @DisplayName("비중만 새로 배워도 새 순위로 알리고, 이어 읽는 쪽은 앞의 비중을 쓴다")
    fun learnsWeights() {
        val page = reader.search(query, 7)
        val next = query.copy(cursor = page.nextCursor)
        val shifts = mapOf(RecommendCategory.PAY to 0.3)
        store.tastes += first.plusMinutes(10) to LearnedTaste(25, true, shifts, 3.0, 8.0, null)

        assertThat(page.ranking!!.ratingCount).isZero()
        assertThat(reader.search(next, 7).ranking!!.isOutdated).isTrue()
        assertThat(reader.search(next, 7).items.map { it.id }).isEqualTo((938L downTo 927L).toList())
        val fresh = reader.search(query, 7)
        assertThat(fresh.ranking!!.ratingCount).isEqualTo(25)
        val cursor = SearchCursor.decode(fresh.nextCursor!!) as SearchCursor.Recommended
        assertThat(cursor.weightValues[RecommendCategory.PAY]).isEqualTo(32)
        assertThat(reader.search(query.copy(cursor = fresh.nextCursor), 7).ranking!!.isOutdated).isFalse()
    }

    @Test
    @DisplayName("바뀐 점수가 없어도 마지막으로 계산을 마친 시각을 알려 준다")
    fun tellsCheckedTime() {
        val finished = first.plusHours(5)
        every { runs.findLastSucceeded(PipelineRun.RECOMMEND_SCORE) } returns mockk { every { finishedAt } returns finished }
        assertThat(reader.search(query, 7).ranking!!.computedAt).isEqualTo(finished)

        // 다른 회원의 실패로 성공 기록이 멈춰도 내 점수가 새로 남은 시각보다 앞서지 않음
        store.rows += Triple(finished.plusHours(1), 1L, 0.5)
        assertThat(reader.search(query, 7).ranking!!.computedAt).isEqualTo(finished.plusHours(1))
    }

    @Test
    @DisplayName("계산한 적이 없으면 새 공고부터 보이고, 도중에 첫 계산이 끝나도 순서를 지킨다")
    fun readsBeforeFirstScore() {
        store.rows.clear()
        assertThat(reader.search(query, 7).ranking!!.computedAt).isNull()

        val ids = readAll { page -> if (page == 0) store.rows += Triple(first, 1L, 1.0) }

        assertThat(ids).isEqualTo((1000L downTo 1L).toList())
    }

    @Test
    @DisplayName("맞는 공고가 없으면 검색을 다시 부르지 않는다")
    fun returnsEmpty() {
        open.clear()

        val result = reader.search(query, 7)

        assertThat(result.items).isEmpty()
        assertThat(result.nextCursor).isNull()
        verify(exactly = 0) { searchPort.search(any()) }
    }

    @Test
    @DisplayName("다른 정렬이나 다른 카테고리의 커서, 고친 커서는 거절한다")
    fun rejectsForeignCursor() {
        val own = reader.search(query, 7).nextCursor!!
        val byGrowth = query.copy(recommendCategory = RecommendCategory.GROWTH, cursor = own)
        val decoded = SearchCursor.decode(own) as SearchCursor.Recommended
        val foreign = SearchCursor.encode(SearchCursor.Popular(3))

        listOf(byGrowth, query.copy(cursor = foreign), query.copy(cursor = "broken")).forEach {
            assertThatThrownBy { reader.search(it, 7) }.isInstanceOf(InvalidCursorException::class.java)
        }
        // 커서에는 비중과 점수가 있어 오류 메시지에 원문을 싣지 않음
        assertThatThrownBy { SearchCursor.decode("eyJ0eXBlIjoic2VjcmV0In0") }.hasMessageNotContaining("secret")
        assertThatThrownBy { decoded.copy(asOf = "yesterday") }.isInstanceOf(RuntimeException::class.java)
        assertThatThrownBy { decoded.copy(asOf = "+300000-01-01T00:00") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { decoded.copy(weightValues = emptyMap()) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
