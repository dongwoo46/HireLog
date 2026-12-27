package com.hirelog.api.job.application.summary.query

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonProperty
import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.job.domain.type.PostingStatus
import com.hirelog.api.recommend.application.ranking.RecommendationView
import com.hirelog.api.relation.domain.model.JobRating
import com.hirelog.api.relation.domain.type.CompanyInterestLevel
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * JobSummary 검색 결과 (무한스크롤 Search After 방식)
 *
 * - hasNext: size+1 fetch로 다음 페이지 존재 여부 판별
 * - nextCursor: 다음 페이지 요청 시 cursor 파라미터로 전달
 *   null이면 마지막 페이지
 */
data class JobSummarySearchResult(
    val items: List<JobSummarySearchItem>,
    val size: Int,
    val hasNext: Boolean,
    val nextCursor: String?,
    /** 추천순에만 있음 */
    val ranking: RankingView? = null,
)

data class RankingView(
    /** 순위를 마지막으로 확인한 시각. 바뀐 점수가 없어도 새로워짐. 계산한 적이 없으면 null */
    val computedAt: LocalDateTime?,
    /** 이 시각까지의 점수로 줄 세움. 계산한 적이 없으면 null */
    val rankedUntil: LocalDateTime? = null,
    /** 목록을 내리는 사이 점수나 비중이 바뀜 */
    @get:JsonProperty("isOutdated")
    val isOutdated: Boolean,
    /** 배우는 데 쓴 내 평점 수 */
    val ratingCount: Int = 0,
)

/**
 * 검색 결과 항목
 *
 * 목록 조회에 필요한 최소 필드만 포함
 * 상세 데이터는 GET /api/job-summary/{id}로 조회
 *
 * isSaved / memberJobSummaryId / memberSaveType:
 * - OpenSearch 검색 후 DB two-query enrichment로 채워짐
 * - 기본값은 미저장 상태
 */
data class JobSummarySearchItem(
    val id: Long,
    val brandName: String,
    val brandPositionName: String?,
    val positionCategoryName: String,
    val careerType: String,
    override val companyDomain: String?,
    val companySize: String?,
    val summaryText: String,
    override val techStackParsed: List<String>?,
    val createdAt: LocalDateTime,
    val isSaved: Boolean = false,
    val memberJobSummaryId: Long? = null,
    val memberSaveType: String? = null,
    @JsonIgnore
    val postingStatus: PostingStatus = PostingStatus.OPEN,
    val closedDate: LocalDate? = null,
    val positionName: String? = null,
    val careerYears: String? = null,
    override val minYears: Int? = null,
    override val maxYears: Int? = null,
    val location: String? = null,
    // JSON 이름에서 is 가 빠지지 않게 고정
    @get:JsonProperty("isRemote")
    val isRemote: Boolean? = null,
    /** 주요 업무와 자격 요건의 앞 몇 줄 */
    val responsibilityLines: List<String> = emptyList(),
    val requirementLines: List<String> = emptyList(),
    /** 아래는 로그인한 회원에게만 채움 */
    val rating: JobRating? = null,
    val company: CompanyBriefView? = null,
    val interestLevel: CompanyInterestLevel? = null,
    val judgement: JobJudgement? = null,
    val recommendation: RecommendationView? = null,
) : JudgedPosting {
    /** 마감 표시 여부. 마감일이 지난 공고도 포함 */
    val closed: Boolean
        get() = postingStatus.isClosedOn(LocalDate.now(), closedDate)
}
