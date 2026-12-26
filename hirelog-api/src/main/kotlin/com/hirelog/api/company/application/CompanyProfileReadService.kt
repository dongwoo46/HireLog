package com.hirelog.api.company.application

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyNoMatchReason
import com.hirelog.api.company.application.view.CompanyProfileDetailView
import com.hirelog.api.company.application.view.CompanyProfileListView
import com.hirelog.api.company.application.view.CompanySourceStatus
import com.hirelog.api.company.application.view.CompanySourceView
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 저장한 회사의 목록과 출처별 상세 */
@Service
@Transactional(readOnly = true)
class CompanyProfileReadService(
    private val query: CompanyInfoQuery,
    private val wantedReader: WantedCompanyReader,
    private val pensionReader: CompanyPensionReader,
    private val corporationReader: CompanyCorporationReader,
    private val disclosureReader: CompanyDisclosureReader,
    private val summaryReader: CompanySummaryReader,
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

    fun findDetail(id: Long): CompanyProfileDetailView? {
        val company = query.findById(id) ?: return null
        val pension = sourceViewOf(company, CompanyDataSource.NPS, pensionReader.pension(company))
        val corporation =
            sourceViewOf(company, CompanyDataSource.FSC, corporationReader.read(company)).orBasisNotMatched(pension)
        return CompanyProfileDetailView(
            id = company.id,
            name = company.name,
            wanted = wantedReader.read(company),
            pension = pension,
            corporation = corporation,
            disclosure =
                sourceViewOf(company, CompanyDataSource.DART, disclosureReader.read(company))
                    .orBasisNotMatched(corporation),
            estimate = pensionReader.estimate(company),
        )
    }

    private fun toListView(company: CompanyRecord) =
        CompanyProfileListView(
            id = company.id,
            name = company.name,
            industry = wantedReader.read(company)?.industry,
            summary = summaryReader.readForList(company),
        )

    private fun <T> sourceViewOf(
        company: CompanyRecord,
        source: CompanyDataSource,
        data: T?,
    ): CompanySourceView<T> {
        val row = company.source(source)
        val status =
            when (row?.status) {
                null -> CompanySourceStatus.PENDING

                CompanySourceStatus.FETCHED.name -> CompanySourceStatus.FETCHED

                CompanySourceStatus.NO_MATCH.name -> CompanySourceStatus.NO_MATCH

                // 수집기는 읽다가 실패했을 때만 PENDING 행을 만듦
                else -> CompanySourceStatus.FAILED
            }
        // 정해진 이유 값만 내보냄. 내부 오류 문구일 수 있음
        val reason =
            CompanyNoMatchReason.entries.find { status == CompanySourceStatus.NO_MATCH && it.name == row?.reason }
        return CompanySourceView(status, reason, data)
    }

    /** 앞 출처에서 확인하지 못한 회사는 수집기가 이 출처를 찾지 않음 */
    private fun <T> CompanySourceView<T>.orBasisNotMatched(basis: CompanySourceView<*>): CompanySourceView<T> =
        if (status == CompanySourceStatus.PENDING && basis.status == CompanySourceStatus.NO_MATCH) {
            copy(status = CompanySourceStatus.NO_MATCH, reason = CompanyNoMatchReason.BASIS_NOT_MATCHED)
        } else {
            this
        }
}
