package com.hirelog.api.company.application

import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.view.CompanyInfoView
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 공고를 낸 회사의 정보와 대표값 */
@Service
@Transactional(readOnly = true)
class CompanyInfoReadService(
    private val query: CompanyInfoQuery,
    private val wantedReader: WantedCompanyReader,
    private val summaryReader: CompanySummaryReader,
) {
    fun findByPostingUrl(postingUrl: String): CompanyInfoView? {
        val company = query.findByPostingUrl(postingUrl) ?: return null
        return wantedReader.read(company)?.copy(companyId = company.id, summary = summaryReader.read(company))
    }
}
