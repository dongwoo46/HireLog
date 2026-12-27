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
 * 트랜잭션은 회원마다 하나(RecommendFeatureWriteService). 중간에 멈추면 다음 회차가 이어서 채움
 */
@Service
class RecommendFeatureService(
    private val store: RecommendFeatureStore,
    private val writeService: RecommendFeatureWriteService,
    private val companyQuery: CompanyInfoQuery,
    private val briefReader: CompanyBriefReader,
    private val featureReader: CompanyFeatureReader,
    private val judgeReader: MemberJudgeReader,
) {
    companion object {
        private const val PERCENT = 100.0
        private const val READ_SIZE = 200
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

    private class Companies(
        val companyIds: Map<Long, Long>,
        val values: Map<Long, CompanyValues>,
    ) {
        fun of(posting: FeaturePosting): CompanyValues? = companyIds[posting.id]?.let(values::get)

        fun idOf(posting: FeaturePosting): Long? = companyIds[posting.id]

        fun isReadable(posting: FeaturePosting): Boolean = idOf(posting)?.let(values::containsKey) ?: true
    }

    fun refresh(): FeatureRefresh {
        val postings = store.findPostings()
        val companies = readCompanies(postings)
        val changes = store.findMemberIds().map { saveMember(it, postings, companies) }
        val open = postings.filter { it.isOpen }.map { companies.of(it)?.feature }
        val companyCount =
            companies.companyIds.values
                .distinct()
                .size
        return FeatureRefresh(
            openPostings = open.size,
            companies = companyCount,
            salaryCompanies = companies.values.values.count { it.feature.averageSalary != null },
            brokenCompanies = companyCount - companies.values.size,
            members = changes.size,
            failedMembers = changes.count { it == null },
            changed = changes.sumOf { it ?: 0 },
            filledPercent = filledPercent(open),
        )
    }

    /** 원본 JSON 은 묶음마다 버리고 계산한 값만 남김. 공고가 늘어도 한 번에 올리는 양이 같음 */
    private fun readCompanies(postings: List<FeaturePosting>): Companies {
        val companyIds = mutableMapOf<Long, Long>()
        val values = mutableMapOf<Long, CompanyValues>()
        postings.chunked(READ_SIZE).forEach { chunk ->
            val records = companyQuery.findByPostingIds(chunk.map { it.id })
            records.forEach { (postingId, company) -> companyIds[postingId] = company.id }
            records.values
                .distinctBy { it.id }
                .filter { it.id !in values }
                .forEach { company -> read(company)?.let { values[company.id] = it } }
        }
        return Companies(companyIds, values)
    }

    /** @return 바뀐 공고 수. 한 회원의 기준이 깨져도 나머지 회원은 계산해야 해서 실패는 null */
    private fun saveMember(
        memberId: Long,
        postings: List<FeaturePosting>,
        companies: Companies,
    ): Int? =
        runCatching {
            val judge = judgeReader.read(memberId)
            val features =
                writable(memberId, postings, companies).associate { posting ->
                    val company = companies.of(posting)
                    posting.id to RecommendFeature(company?.feature, judge.judge(posting, company?.brief))
                }
            writeService.save(memberId, features)
        }.onFailure {
            // DB 드라이버가 저장하려던 값(연봉 차이)을 메시지에 실어 종류와 자리만 남김
            log.error(
                "[RECOMMEND_MEMBER_FAILED] memberId={}, type={}, at={}",
                memberId,
                it.javaClass.simpleName,
                it.stackTrace.firstOrNull(),
            )
        }.getOrNull()

    /** 못 읽은 회사의 공고는 앞서 저장한 값을 둠. 다른 회사의 값이면 «회사 모름» 으로 바꿈 */
    private fun writable(
        memberId: Long,
        postings: List<FeaturePosting>,
        companies: Companies,
    ): List<FeaturePosting> {
        if (postings.all(companies::isReadable)) return postings
        val saved = store.findCompanyIds(memberId)
        return postings.filter { companies.isReadable(it) || saved[it.id] != companies.idOf(it) }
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
