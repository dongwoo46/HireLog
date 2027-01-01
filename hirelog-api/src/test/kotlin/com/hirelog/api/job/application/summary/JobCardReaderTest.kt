package com.hirelog.api.job.application.summary

import com.hirelog.api.company.application.CompanyBriefReader
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.job.application.summary.query.JobSummarySearchItem
import com.hirelog.api.job.domain.type.JobGroup
import com.hirelog.api.member.application.port.MemberQuery
import com.hirelog.api.recommend.application.ranking.RecommendationReader
import com.hirelog.api.recommend.application.ranking.port.RecommendationStore
import com.hirelog.api.recommend.domain.PostingReason
import com.hirelog.api.recommend.domain.PostingScore
import com.hirelog.api.recommend.domain.RecommendCategory
import com.hirelog.api.recommend.domain.RecommendLevel
import com.hirelog.api.recommend.domain.RecommendWeights
import com.hirelog.api.recommend.domain.RecommendationBoard
import com.hirelog.api.relation.application.companyinterest.port.CompanyInterestQuery
import com.hirelog.api.relation.application.jobpreference.JobPreference
import com.hirelog.api.relation.application.jobpreference.JobPreferenceService
import com.hirelog.api.relation.application.memberjobsummary.port.MemberJobSummaryQuery
import com.hirelog.api.relation.application.memberjobsummary.view.JobSummarySavedStateView
import com.hirelog.api.relation.domain.model.JobRating
import com.hirelog.api.relation.domain.type.CompanyInterestLevel
import com.hirelog.api.relation.domain.type.MemberJobSummarySaveType
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("공고 카드에 회원별 값 붙이기 테스트")
class JobCardReaderTest {
    private val savedQuery = mockk<MemberJobSummaryQuery>()
    private val companyQuery = mockk<CompanyInfoQuery>()
    private val briefReader = mockk<CompanyBriefReader>()
    private val interestQuery = mockk<CompanyInterestQuery>()
    private val preferences = mockk<JobPreferenceService>()
    private val memberQuery = mockk<MemberQuery>()
    private val judgeReader = MemberJudgeReader(preferences, memberQuery, companyQuery, briefReader)
    private val store = mockk<RecommendationStore>()
    private val recommendations = RecommendationReader(store, mockk())
    private val reader = JobCardReader(savedQuery, companyQuery, briefReader, interestQuery, judgeReader, recommendations)
    private val company = CompanyRecord(5, "예시회사", emptyList(), "WANTED")
    private val brief = CompanyBriefView(5, "예시회사", null, null, emptyList(), null, null)

    @BeforeEach
    fun setUp() {
        every { savedQuery.findSavedStatesByJobSummaryIds(any(), any()) } returns emptyMap()
        every { companyQuery.findByPostingIds(any()) } returns emptyMap()
        every { interestQuery.findLevels(any()) } returns emptyMap()
        every { preferences.get(any()) } returns JobPreference()
        every { memberQuery.findDetailById(any()) } returns null
        every { briefReader.read(company) } returns brief
    }

    private fun item(id: Long) =
        JobSummarySearchItem(
            id = id,
            brandName = "예시회사",
            brandPositionName = null,
            positionCategoryName = "",
            careerType = "BOTH",
            companyDomain = null,
            companySize = null,
            summaryText = "",
            techStackParsed = null,
            createdAt = LocalDateTime.now(),
        )

    @Test
    @DisplayName("저장 상태와 평점을 공고마다 붙이고, 평점만 매긴 공고는 저장으로 보지 않는다")
    fun attachesSavedState() {
        val rating = JobRating(total = 4)
        every { savedQuery.findSavedStatesByJobSummaryIds(7, setOf(1, 2, 3)) } returns
            mapOf(
                1L to JobSummarySavedStateView(1, 100, MemberJobSummarySaveType.APPLY),
                2L to JobSummarySavedStateView(2, 200, MemberJobSummarySaveType.UNSAVED, rating),
            )

        val (applied, rated, untouched) = reader.attach(listOf(item(1), item(2), item(3)), 7, null)

        assertThat(applied.isSaved).isTrue()
        assertThat(applied.memberSaveType).isEqualTo("APPLY")
        assertThat(rated.isSaved).isFalse()
        assertThat(rated.rating).isEqualTo(rating)
        assertThat(untouched.memberJobSummaryId).isNull()
        assertThat(untouched.rating).isNull()
    }

    @Test
    @DisplayName("같은 회사의 공고에는 같은 관심 단계를 붙이고, 공고가 늘어도 한 번씩만 조회한다")
    fun attachesCompany() {
        every { companyQuery.findByPostingIds(setOf(1, 2, 3)) } returns mapOf(1L to company, 2L to company)
        every { interestQuery.findLevels(7) } returns mapOf(5L to CompanyInterestLevel.TOP)

        val items = reader.attach(listOf(item(1), item(2), item(3)), 7, null)

        assertThat(items.map { it.interestLevel }).containsExactly(CompanyInterestLevel.TOP, CompanyInterestLevel.TOP, null)
        assertThat(items.map { it.company }).containsExactly(brief, brief, null)
        verify(exactly = 1) { companyQuery.findByPostingIds(any()) }
        verify(exactly = 1) { interestQuery.findLevels(any()) }
        verify(exactly = 1) { savedQuery.findSavedStatesByJobSummaryIds(any(), any()) }
    }

    @Test
    @DisplayName("회사 값을 읽지 못해도 공고와 저장 상태는 보여준다")
    fun survivesCompanyFailure() {
        every { companyQuery.findByPostingIds(any()) } throws IllegalStateException("broken")

        assertThat(reader.attach(listOf(item(1)), 7, null).single().company).isNull()
    }

    @Test
    @DisplayName("내 지금 회사를 읽지 못해도 목록과 나머지 판단은 보여준다")
    fun survivesCurrentCompanyFailure() {
        every { preferences.get(7) } returns JobPreference(skills = listOf("Kotlin"), currentCompanyProfileId = 5)
        every { companyQuery.findById(5) } returns company
        every { briefReader.read(company) } throws IllegalStateException("broken")

        val item = reader.attach(listOf(item(1).copy(techStackParsed = listOf("Kotlin"))), 7, null).single()

        assertThat(item.judgement!!.matchedSkills).containsExactly("Kotlin")
        assertThat(item.judgement!!.salaryDiff).isNull()
    }

    @Test
    @DisplayName("순위표를 주면 추천 단계와 이유를 붙이고, 계산하지 않은 공고는 비운다")
    fun attachesRecommendation() {
        val now = LocalDateTime.now()
        val posting = PostingScore(1, JobGroup.DEVELOPMENT, true, mapOf(RecommendCategory.GROWTH to 1.0))
        val board =
            RecommendationBoard(now, RecommendWeights.DEFAULT, listOf(posting, PostingScore(3, JobGroup.DEVELOPMENT, true, emptyMap())))
        every { store.findReasons(7, now, listOf(1)) } returns mapOf(1L to PostingReason(emptyMap(), emptyMap()))

        val (scored, waiting) = reader.attach(listOf(item(1), item(2)), 7, board)

        assertThat(scored.recommendation!!.level).isEqualTo(RecommendLevel.STRONG)
        assertThat(waiting.recommendation).isNull()
    }

    @Test
    @DisplayName("공고가 없으면 아무것도 조회하지 않는다")
    fun skipsEmpty() {
        assertThat(reader.attach(emptyList(), 7, null)).isEmpty()
        verify(exactly = 0) { savedQuery.findSavedStatesByJobSummaryIds(any(), any()) }
    }
}
