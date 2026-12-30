package com.hirelog.api.company.application

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.port.CompanySearchPort
import com.hirelog.api.company.application.view.CompanyProfileDetailView
import com.hirelog.api.company.application.view.CompanyProfileListView
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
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
    private val searchPort: CompanySearchPort,
) {
    companion object {
        private const val MAX_PAGE_SIZE = 100

        // 더 길면 OpenSearch 가 부분 일치 질의를 거절(한글 400자에서 확인)
        private const val MAX_KEYWORD_LENGTH = 100
    }

    // 검색 서버를 기다리는 동안 DB 연결을 잡지 않음. NOT_SUPPORTED 는 호출자의 트랜잭션 자료를 못 읽음
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    fun findPage(
        name: String?,
        page: Int,
        size: Int,
        filter: CompanyListFilter = CompanyListFilter(),
    ): PagedResult<CompanyProfileListView> {
        require(page >= 0) { "page must be >= 0" }
        require(size in 1..MAX_PAGE_SIZE) { "size must be between 1 and $MAX_PAGE_SIZE" }
        val keyword = name.orEmpty().trim()
        require(keyword.length <= MAX_KEYWORD_LENGTH) { "검색어는 ${MAX_KEYWORD_LENGTH}자까지 적을 수 있어요." }
        val hits = searchPort.search(keyword, filter.toCriteria(), page, size)
        // 번호로 읽으면 이름 순서라 검색 순서로 다시 맞춤
        val found = query.findByIds(hits.ids).associateBy { it.id }
        val items = hits.ids.mapNotNull(found::get).map(::toListView)
        return PagedResult.of(items, page, size, hits.total)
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

    /** 목록에 없는 회사(회원이 지금 회사로만 고른 사업장)는 번호로도 열지 못함 */
    fun findDetail(id: Long): CompanyProfileDetailView? = query.findByIds(listOf(id)).firstOrNull()?.let(detailReader::read)

    private fun toListView(company: CompanyRecord) =
        CompanyProfileListView(
            id = company.id,
            name = company.name,
            industry = wantedReader.read(company)?.industry,
            summary = summaryReader.readForList(company),
        )
}
