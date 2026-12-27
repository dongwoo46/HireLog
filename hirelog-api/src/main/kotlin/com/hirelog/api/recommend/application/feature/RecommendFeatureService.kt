package com.hirelog.api.recommend.application.feature

import com.hirelog.api.common.logging.log
import com.hirelog.api.company.application.CompanyBriefReader
import com.hirelog.api.company.application.CompanyFeatureReader
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.company.application.view.CompanyFeatureView
import com.hirelog.api.job.application.summary.MemberJudgeReader
import com.hirelog.api.recommend.application.feature.port.RecommendFeatureStore
import org.springframework.stereotype.Service
import kotlin.math.roundToInt

/**
 * 공고마다 회사 값과 비교값을 저장
 *
 * 트랜잭션 없음: 공고마다 같은 값을 다시 써도 결과가 같아, 중간에 멈추면 다음 회차가 이어서 채움
 */
@Service
class RecommendFeatureService(
    private val store: RecommendFeatureStore,
    private val companyQuery: CompanyInfoQuery,
    private val briefReader: CompanyBriefReader,
    private val featureReader: CompanyFeatureReader,
    private val judgeReader: MemberJudgeReader,
) {
    companion object {
        private const val PERCENT = 100.0
        private val COVERED: Map<String, (CompanyFeatureView) -> Any?> =
            mapOf(
                "domain" to CompanyFeatureView::domain,
                "employees" to CompanyFeatureView::employees,
                "sales" to CompanyFeatureView::sales,
                "operatingProfit" to CompanyFeatureView::operatingProfit,
                "averageSalary" to CompanyFeatureView::averageSalary,
                "estimatedSalary" to CompanyFeatureView::estimatedSalary,
                "salesGrowthPercent" to CompanyFeatureView::salesGrowthPercent,
                "employeeGrowthPercent" to CompanyFeatureView::employeeGrowthPercent,
                "foundedYear" to CompanyFeatureView::foundedYear,
                "leaverPercent" to CompanyFeatureView::leaverPercent,
                "isListed" to CompanyFeatureView::isListed,
                "isDisclosed" to CompanyFeatureView::isDisclosed,
                "isVenture" to CompanyFeatureView::isVenture,
            )
    }

    private class CompanyValues(
        val brief: CompanyBriefView,
        val feature: CompanyFeatureView,
    )

    fun refresh(): FeatureRefresh {
        val postings = store.findPostings()
        val companyOf = companyQuery.findByPostingIds(postings.map { it.id })
        val companies = companyOf.values.distinctBy { it.id }
        val values = companies.mapNotNull { company -> read(company)?.let { company.id to it } }.toMap()
        // 못 읽은 회사를 «회사 모름» 으로 덮어쓰지 않게 뺌
        val readable = postings.filter { posting -> companyOf[posting.id]?.let { it.id in values } ?: true }

        fun valuesOf(posting: FeaturePosting) = companyOf[posting.id]?.let { values[it.id] }
        val memberIds = store.findMemberIds()
        val changed =
            memberIds.sumOf { memberId ->
                val judge = judgeReader.read(memberId)
                val features =
                    readable.associate { posting ->
                        val company = valuesOf(posting)
                        posting.id to RecommendFeature(company?.feature, judge.judge(posting, company?.brief))
                    }
                store.upsert(memberId, features)
            }
        val open = postings.filter { it.isOpen }.map { valuesOf(it)?.feature }
        return FeatureRefresh(
            openPostings = open.size,
            companies = companies.size,
            salaryCompanies = values.values.count { it.feature.averageSalary != null },
            brokenCompanies = companies.size - values.size,
            members = memberIds.size,
            changed = changed,
            filledPercent = filledPercent(open),
        )
    }

    private fun filledPercent(features: List<CompanyFeatureView?>): Map<String, Int> =
        COVERED.mapValues { (_, valueOf) -> percentOf(features.count { it?.let(valueOf) != null }, features.size) }

    // 회사 하나의 원본이 깨져도 나머지 공고는 계산해야 함. 건수는 호출한 쪽이 장애로 알림
    private fun read(company: CompanyRecord): CompanyValues? =
        runCatching {
            val brief = briefReader.read(company)
            CompanyValues(brief, featureReader.read(company, brief))
        }.onFailure { log.error("[RECOMMEND_COMPANY_UNREADABLE] companyId={}", company.id, it) }.getOrNull()

    private fun percentOf(
        part: Int,
        whole: Int,
    ): Int = if (whole == 0) 0 else (part * PERCENT / whole).roundToInt()
}
