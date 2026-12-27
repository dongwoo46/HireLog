package com.hirelog.api.company.application

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyProfileDetailView
import com.hirelog.api.company.application.view.CompanyProfileListView
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 저장한 회사의 목록과 출처별 상세 */
@Service
@Transactional(readOnly = true)
class CompanyProfileReadService(
    private val query: CompanyInfoQuery,
    private val wantedReader: WantedCompanyReader,
    private val summaryReader: CompanySummaryReader,
    private val detailReader: CompanyDetailReader,
    private val briefCatalog: CompanyBriefCatalog,
) {
    companion object {
        private const val MAX_PAGE_SIZE = 100
    }

    fun findPage(
        name: String?,
        page: Int,
        size: Int,
        filter: CompanyListFilter = CompanyListFilter(),
    ): PagedResult<CompanyProfileListView> {
        require(page >= 0) { "page must be >= 0" }
        require(size in 1..MAX_PAGE_SIZE) { "size must be between 1 and $MAX_PAGE_SIZE" }
        // NUL 글자는 PostgreSQL 이 받지 않음
        val keyword = name?.replace("\u0000", "")?.trim()
        if (filter != CompanyListFilter()) return filteredPage(keyword.orEmpty(), page, size, filter)
        val items = query.findPage(keyword, page, size).map(::toListView)
        return PagedResult.of(items, page, size, query.count(keyword))
    }

    /** 고를 수 있는 업종. 회사가 많은 것부터 */
    fun findIndustries(): List<String> =
        briefCatalog
            .read()
            .mapNotNull { it.industry }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }

    /** 보관한 회사 값으로 골라 그 쪽의 회사만 다시 읽음. 새 회사와 바뀐 값은 최대 10분 늦게 반영 */
    private fun filteredPage(
        keyword: String,
        page: Int,
        size: Int,
        filter: CompanyListFilter,
    ): PagedResult<CompanyProfileListView> {
        val matched = briefCatalog.read().filter { it.name.contains(keyword, ignoreCase = true) && filter.matches(it) }
        val from = (page.toLong() * size).coerceAtMost(matched.size.toLong()).toInt()
        val ids = matched.subList(from, minOf(from + size, matched.size)).map { it.id }
        return PagedResult.of(query.findByIds(ids).map(::toListView), page, size, matched.size.toLong())
    }

    /** 국민연금에서 고른 회사는 누군가의 지금 회사라는 뜻이라 번호로 열지 못함 */
    fun findDetail(id: Long): CompanyProfileDetailView? =
        query
            .findById(id)
            ?.takeIf { it.source(CompanyDataSource.WANTED) != null }
            ?.let(detailReader::read)

    private fun toListView(company: CompanyRecord) =
        CompanyProfileListView(
            id = company.id,
            name = company.name,
            industry = wantedReader.read(company)?.industry,
            summary = summaryReader.readForList(company),
        )
}
