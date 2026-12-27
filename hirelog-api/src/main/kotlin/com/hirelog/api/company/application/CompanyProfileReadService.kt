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
) {
    companion object {
        private const val MAX_PAGE_SIZE = 100
    }

    fun findPage(
        name: String?,
        page: Int,
        size: Int,
    ): PagedResult<CompanyProfileListView> {
        require(page >= 0) { "page must be >= 0" }
        require(size in 1..MAX_PAGE_SIZE) { "size must be between 1 and $MAX_PAGE_SIZE" }
        // NUL 글자는 PostgreSQL 이 받지 않음
        val keyword = name?.replace("\u0000", "")?.trim()
        val items = query.findPage(keyword, page, size).map(::toListView)
        return PagedResult.of(items, page, size, query.count(keyword))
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
