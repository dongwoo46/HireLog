package com.hirelog.api.recommend.application.feature

import com.hirelog.api.company.application.view.CompanyFeatureView
import com.hirelog.api.job.application.summary.query.JobJudgement
import com.hirelog.api.job.application.summary.query.JudgedPosting
import com.hirelog.api.job.application.summary.query.JudgementBasis

/** 공고 하나의 추천 재료. 수집기(Python)가 이 이름 그대로 읽음 */
data class RecommendFeature(
    /** 회사를 모르면 null */
    val company: CompanyFeatureView?,
    val judgement: JobJudgement,
    val basis: JudgementBasis,
)

data class FeaturePosting(
    val id: Long,
    override val techStackParsed: List<String>,
    override val companyDomain: String?,
    override val minYears: Int?,
    override val maxYears: Int?,
    val isOpen: Boolean,
) : JudgedPosting

/** 한 회차의 결과. 채워진 비율은 열린 공고 기준 */
data class FeatureRefresh(
    val openPostings: Int,
    val companies: Int,
    /** 실제 평균 연봉이 있는 회사. 연봉 모델의 정답 수 */
    val salaryCompanies: Int,
    val brokenCompanies: Int,
    val members: Int,
    val failedMembers: Int,
    val changed: Int,
    val filledPercent: Map<String, Int>,
) {
    /** 저장된 값이 하나도 없는 회차. 회원이 없는 것은 실패가 아님 */
    fun hasOnlyFailures(): Boolean = members > 0 && failedMembers == members
}
