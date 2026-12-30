package com.hirelog.api.company.application

import com.hirelog.api.company.application.port.CompanyDocument
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.port.CompanySearchPort
import com.hirelog.api.company.application.view.CompanyMetricType
import org.springframework.stereotype.Service

/** 저장한 회사 정보를 검색 색인에 옮김 */
@Service
class CompanyIndexService(
    private val query: CompanyInfoQuery,
    private val briefReader: CompanyBriefReader,
    private val wantedReader: WantedCompanyReader,
    private val pensionReader: CompanyPensionReader,
    private val searchPort: CompanySearchPort,
) {
    fun syncAll() = searchPort.replaceAll { query.findAll().map(::documentOf) }

    fun sync(id: Long) = query.findByIds(listOf(id)).forEach { searchPort.save(documentOf(it)) }

    private fun documentOf(company: CompanyRecord): CompanyDocument {
        val brief = briefReader.read(company)
        val wanted = wantedReader.read(company)
        return CompanyDocument(
            id = company.id,
            name = company.name,
            aliases = listOfNotNull(wanted?.name?.takeIf(String::isNotBlank)) + pensionReader.workplaceNames(company),
            industry = brief.industry,
            texts = listOfNotNull(wanted?.description, wanted?.address) + wanted?.tags.orEmpty(),
            employees = brief.valueOf(CompanyMetricType.EMPLOYEES),
            sales = brief.valueOf(CompanyMetricType.SALES),
            salary =
                brief.valueOf(CompanyMetricType.AVERAGE_SALARY) ?: brief.valueOf(CompanyMetricType.ESTIMATED_SALARY),
        )
    }
}
