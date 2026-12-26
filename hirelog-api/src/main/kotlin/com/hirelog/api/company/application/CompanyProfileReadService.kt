package com.hirelog.api.company.application

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyNoMatchReason
import com.hirelog.api.company.application.view.CompanyProfileDetailView
import com.hirelog.api.company.application.view.CompanyProfileListView
import com.hirelog.api.company.application.view.CompanySourceStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 저장한 회사의 목록과 출처별 상세 */
@Service
@Transactional(readOnly = true)
class CompanyProfileReadService(
    private val query: CompanyInfoQuery,
    private val wantedReader: WantedCompanyReader,
    private val pensionReader: CompanyPensionReader,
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
        val pensionStatus = pensionStatusOf(company)
        return CompanyProfileDetailView(
            id = company.id,
            name = company.name,
            wanted = wantedReader.read(company),
            pension = pensionReader.pension(company),
            pensionStatus = pensionStatus,
            pensionReason =
                CompanyNoMatchReason.entries.find {
                    pensionStatus == CompanySourceStatus.NO_MATCH &&
                        it.name == company.source(CompanyDataSource.NPS)?.reason
                },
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

    private fun pensionStatusOf(company: CompanyRecord): CompanySourceStatus {
        val pension = company.source(CompanyDataSource.NPS) ?: return CompanySourceStatus.PENDING
        // 수집기는 읽다가 실패했을 때만 PENDING 행을 만듦
        return CompanySourceStatus.entries.find { it.name == pension.status && it != CompanySourceStatus.PENDING }
            ?: CompanySourceStatus.FAILED
    }
}
