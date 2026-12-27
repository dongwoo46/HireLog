package com.hirelog.api.job.application.summary

import com.hirelog.api.company.application.CompanyBriefReader
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.job.application.summary.port.JobSummaryQuery
import com.hirelog.api.job.application.summary.query.JobCardConditions
import com.hirelog.api.job.application.summary.query.PostingIdFilter
import com.hirelog.api.job.application.summary.query.RatingFilter
import com.hirelog.api.job.domain.type.CompanyDomain
import com.hirelog.api.relation.application.companyinterest.port.CompanyInterestQuery
import com.hirelog.api.relation.application.memberjobsummary.port.MemberJobSummaryQuery
import com.hirelog.api.relation.domain.type.CompanyInterestLevel
import org.springframework.stereotype.Component

/** 검색 색인에 없는 조건(관심 단계, 평점, 회사 값)에 맞는 공고 번호를 찾음 */
@Component
class PostingIdResolver(
    private val companyQuery: CompanyInfoQuery,
    private val briefReader: CompanyBriefReader,
    private val interestQuery: CompanyInterestQuery,
    private val memberJobSummaryQuery: MemberJobSummaryQuery,
    private val jobSummaryQuery: JobSummaryQuery,
) {
    /**
     * 회원이 제외한 회사의 공고는 «제외» 단계를 골랐을 때만 나옴
     *
     * @param memberId 관심 단계나 평점 조건이 있으면 반드시 있어야 함
     */
    fun resolve(
        conditions: JobCardConditions,
        memberId: Long?,
    ): PostingIdFilter {
        val rated = if (conditions.ratings.isEmpty()) PostingIdFilter() else ratedFilter(conditions.ratings, checkNotNull(memberId))
        val levels = memberId?.let(interestQuery::findLevels).orEmpty()
        val chosen = conditions.interestLevels
        val interested = if (chosen.isEmpty()) null else postingsAt(levels, chosen)
        val hidden = if (CompanyInterestLevel.EXCLUDED in chosen) emptySet() else postingsAt(levels, setOf(CompanyInterestLevel.EXCLUDED))
        val includes = listOfNotNull(rated.include, interested, companyPostings(conditions))
        return PostingIdFilter(include = includes.reduceOrNull(Set<Long>::intersect), exclude = rated.exclude + hidden)
    }

    private fun ratedFilter(
        ratings: Set<RatingFilter>,
        memberId: Long,
    ): PostingIdFilter {
        val totals = memberJobSummaryQuery.findRatedTotals(memberId)
        val chosen = totals.filterValues { total -> ratings.any { total in it.totals } }.keys
        // 안 매긴 공고는 번호를 알 수 없어, 고르지 않은 점수를 빼는 쪽으로 뒤집음
        return if (RatingFilter.UNRATED in ratings) PostingIdFilter(exclude = totals.keys - chosen) else PostingIdFilter(include = chosen)
    }

    private fun postingsAt(
        levels: Map<Long, CompanyInterestLevel>,
        chosen: Set<CompanyInterestLevel>,
    ): Set<Long> {
        val companyIds = levels.filterValues { it in chosen }.keys
        return if (companyIds.isEmpty()) emptySet() else companyQuery.findPostingIds(companyIds).toSet()
    }

    private fun companyPostings(conditions: JobCardConditions): Set<Long>? {
        val domains = conditions.domains
        if (domains.isEmpty() && !conditions.usesCompanyMetrics) return null
        val companies = companyQuery.findAll().map(briefReader::read).filter { matchesMetrics(it, conditions) }
        val matched = companies.filter { domains.isEmpty() || it.domain in domains }
        val postings = companyQuery.findPostingIds(matched.map { it.id }).toSet()
        return if (conditions.usesCompanyMetrics) postings else postings + postingsByOwnDomain(domains, companies)
    }

    private fun postingsByOwnDomain(
        domains: Set<CompanyDomain>,
        companies: List<CompanyBriefView>,
    ): Set<Long> {
        // 회사에서 도메인을 읽지 못한 공고만 공고에 적힌 도메인으로 찾음. 카드에 보이는 값과 같음
        val known = companyQuery.findPostingIds(companies.filter { it.domain != null }.map { it.id }).toSet()
        return jobSummaryQuery.findIdsByCompanyDomains(domains) - known
    }

    private fun matchesMetrics(
        company: CompanyBriefView,
        conditions: JobCardConditions,
    ): Boolean {
        val employees = company.valueOf(CompanyMetricType.EMPLOYEES)
        val sales = company.valueOf(CompanyMetricType.SALES)
        val salary = company.valueOf(CompanyMetricType.AVERAGE_SALARY) ?: company.valueOf(CompanyMetricType.ESTIMATED_SALARY)
        return (conditions.employees.isEmpty() || conditions.employees.any { employees != null && employees in it.values }) &&
            (conditions.sales.isEmpty() || conditions.sales.any { sales != null && sales in it.values }) &&
            (conditions.minSalary == null || (salary ?: 0) >= conditions.minSalary)
    }
}
