package com.hirelog.api.job.application.summary

import com.hirelog.api.common.exception.BusinessException
import com.hirelog.api.job.application.summary.port.JobSearchPort
import com.hirelog.api.job.application.summary.port.JobSummaryQuery
import com.hirelog.api.job.application.summary.query.JobCardConditions
import com.hirelog.api.job.application.summary.query.JobSummarySearchItem
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchResult
import com.hirelog.api.job.application.summary.query.PostingIdFilter
import com.hirelog.api.job.application.summary.query.RatingFilter
import com.hirelog.api.job.domain.type.JobGroup
import com.hirelog.api.member.application.port.MemberQuery
import com.hirelog.api.recommend.application.ranking.RecommendationReader
import com.hirelog.api.recommend.domain.PostingScore
import com.hirelog.api.recommend.domain.RecommendCategory
import com.hirelog.api.recommend.domain.RecommendLevel
import com.hirelog.api.recommend.domain.RecommendWeights
import com.hirelog.api.recommend.domain.RecommendationBoard
import com.hirelog.api.relation.application.jobpreference.JobPreference
import com.hirelog.api.relation.application.jobpreference.JobPreferenceService
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("JobSummaryReadService 테스트")
class JobSummaryReadServiceTest {
    private lateinit var service: JobSummaryReadService
    private lateinit var jobSummaryQuery: JobSummaryQuery
    private lateinit var searchPort: JobSearchPort
    private lateinit var idResolver: PostingIdResolver
    private lateinit var cardReader: JobCardReader
    private lateinit var preferences: JobPreferenceService
    private lateinit var members: MemberQuery
    private val board = RecommendationBoard(null, RecommendWeights.DEFAULT, emptyList())
    private val recommended = mockk<RecommendedPostingReader>()
    private val recommendations = mockk<RecommendationReader> { every { readLatest(any()) } returns board }

    @BeforeEach
    fun setUp() {
        jobSummaryQuery = mockk()
        searchPort = mockk()
        idResolver = mockk()
        cardReader = mockk()
        preferences = mockk()
        members = mockk()
        service =
            JobSummaryReadService(
                jobSummaryQuery,
                searchPort,
                SearchConditionResolver(idResolver, preferences, members),
                cardReader,
                recommended,
                recommendations,
            )
    }

    private fun searchItem(id: Long) =
        JobSummarySearchItem(
            id = id,
            brandName = "Toss",
            brandPositionName = "Backend Engineer",
            positionCategoryName = "Engineering",
            careerType = "EXPERIENCED",
            companyDomain = null,
            companySize = null,
            summaryText = "요약",
            techStackParsed = listOf("Kotlin"),
            createdAt = LocalDateTime.now(),
        )

    private fun searchResultOf(vararg items: JobSummarySearchItem) =
        JobSummarySearchResult(
            items = items.toList(),
            size = items.size,
            hasNext = false,
            nextCursor = null,
        )

    @Nested
    @DisplayName("search 메서드는")
    inner class SearchTest {
        @Test
        @DisplayName("로그인한 회원에게만 회원별 값을 붙이고 쪽 정보는 그대로 둔다")
        fun attachesMemberValues() {
            val query = JobSummarySearchQuery()
            val found = searchResultOf(searchItem(1L)).copy(hasNext = true, nextCursor = "encodedCursor")
            val hidden = PostingIdFilter(exclude = setOf(9L))
            every { searchPort.search(query) } returns found
            every { idResolver.resolve(query.conditions, 7L) } returns hidden
            every { searchPort.search(query.copy(postingIds = hidden)) } returns found
            every { cardReader.attach(found.items, 7L, board) } returns listOf(searchItem(1L).copy(isSaved = true))

            assertThat(service.search(query, memberId = null)).isEqualTo(found)
            val result = service.search(query, memberId = 7L)

            assertThat(result.items.single().isSaved).isTrue()
            assertThat(result.nextCursor).isEqualTo("encodedCursor")
        }

        @Test
        @DisplayName("회원 조건은 로그인하지 않으면 거절한다")
        fun rejectsMemberConditionWithoutLogin() {
            val conditions = JobCardConditions(ratings = setOf(RatingFilter.UNRATED))

            assertThatThrownBy { service.search(JobSummarySearchQuery(conditions = conditions), memberId = null) }
                .isInstanceOf(BusinessException::class.java)
            verify(exactly = 0) { searchPort.search(any()) }
        }

        @Test
        @DisplayName("추천순은 로그인한 회원만 쓰고, 조건을 푼 다음 추천순 조회에 넘긴다")
        fun delegatesRecommended() {
            val query = JobSummarySearchQuery(sortBy = JobSummarySearchQuery.SortBy.RECOMMENDED)
            val hidden = PostingIdFilter(exclude = setOf(9L))
            val found = searchResultOf(searchItem(1L))
            every { idResolver.resolve(query.conditions, 7L) } returns hidden
            every { recommended.search(query.copy(postingIds = hidden), 7L) } returns found

            assertThat(service.search(query, memberId = 7L)).isEqualTo(found)
            assertThatThrownBy { service.search(query, memberId = null) }.isInstanceOf(BusinessException::class.java)
            verify(exactly = 0) { searchPort.search(any()) }
        }

        @Test
        @DisplayName("다른 정렬에서도 고른 추천 단계의 공고만, 다른 조건과 함께 찾는다")
        fun filtersByLevel() {
            val scores = (1L..20L).map { PostingScore(it, JobGroup.DEVELOPMENT, true, mapOf(RecommendCategory.GROWTH to it / 20.0)) }
            val scored = RecommendationBoard(LocalDateTime.now(), RecommendWeights.DEFAULT, scores)
            val query = JobSummarySearchQuery(recommendLevels = RecommendLevel.entries.toSet())
            val searched = mutableListOf<JobSummarySearchQuery>()
            every { recommendations.readLatest(7L) } returns scored
            every { searchPort.search(capture(searched)) } returns searchResultOf()
            every { cardReader.attach(emptyList(), 7L, scored) } returns emptyList()

            every { idResolver.resolve(any(), 7L) } returns PostingIdFilter(exclude = setOf(9L))
            service.search(query, memberId = 7L)
            every { idResolver.resolve(any(), 7L) } returns PostingIdFilter(include = setOf(1L, 20L))
            service.search(query, memberId = 7L)

            assertThat(searched[0].postingIds).isEqualTo(PostingIdFilter(include = setOf(17L, 18L, 19L, 20L), exclude = setOf(9L)))
            assertThat(searched[1].postingIds.include).containsExactly(20L)
            assertThatThrownBy { service.search(query, memberId = null) }.isInstanceOf(BusinessException::class.java)
        }

        @Test
        @DisplayName("DB 에서 찾은 번호와 내 기술을 검색에 넘긴다")
        fun passesResolvedConditions() {
            val conditions = JobCardConditions(minSalary = 1, matchesMySkills = true)
            val ids = PostingIdFilter(include = setOf(1L))
            val searched = slot<JobSummarySearchQuery>()
            every { idResolver.resolve(conditions, 7L) } returns ids
            every { preferences.get(7L) } returns JobPreference(skills = listOf("Kotlin"))
            every { searchPort.search(capture(searched)) } returns searchResultOf()
            every { cardReader.attach(emptyList(), 7L, board) } returns emptyList()

            service.search(JobSummarySearchQuery(conditions = conditions), memberId = 7L)

            assertThat(searched.captured.postingIds).isEqualTo(ids)
            assertThat(searched.captured.skills).containsExactly("Kotlin")
        }
    }

    @Nested
    @DisplayName("내 연차 조건은")
    inner class MemberYearsTest {
        private fun searchedYears(careerYears: Int?): IntRange? {
            val searched = slot<JobSummarySearchQuery>()
            every { idResolver.resolve(any(), 7L) } returns PostingIdFilter()
            every { members.findDetailById(7L) } returns mockk { every { this@mockk.careerYears } returns careerYears }
            every { searchPort.search(capture(searched)) } returns searchResultOf()
            every { cardReader.attach(emptyList(), 7L, board) } returns emptyList()
            service.search(JobSummarySearchQuery(conditions = JobCardConditions(matchesMyYears = true)), memberId = 7L)
            return searched.captured.memberYears
        }

        @Test
        @DisplayName("회원의 연차로 찾고, 연차를 모르면 아무 공고도 맞지 않는다")
        fun usesMemberYears() {
            assertThat(searchedYears(8)).isEqualTo(8..8)
            assertThat(searchedYears(0)).isEqualTo(0..0)
            assertThat(searchedYears(null)).isEqualTo(IntRange.EMPTY)
        }

        @Test
        @DisplayName("로그인하지 않으면 거절한다")
        fun rejectsGuest() {
            val query = JobSummarySearchQuery(conditions = JobCardConditions(matchesMyYears = true))
            assertThatThrownBy { service.search(query, memberId = null) }.isInstanceOf(BusinessException::class.java)
        }
    }

    @Nested
    @DisplayName("getDetail 메서드는")
    inner class GetDetailTest {
        @Test
        @DisplayName("jobSummaryQuery.findDetailById에 위임하고 그 결과를 반환한다")
        fun shouldDelegateToQueryAndReturnResult() {
            every { jobSummaryQuery.findDetailById(42L, 1L) } returns null

            val result = service.getDetail(42L, 1L)

            assertThat(result).isNull()
            verify { jobSummaryQuery.findDetailById(42L, 1L) }
        }
    }
}
