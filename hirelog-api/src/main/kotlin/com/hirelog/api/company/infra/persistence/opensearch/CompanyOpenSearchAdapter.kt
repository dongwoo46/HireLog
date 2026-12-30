package com.hirelog.api.company.infra.persistence.opensearch

import com.hirelog.api.company.application.port.CompanyDocument
import com.hirelog.api.company.application.port.CompanySearchCriteria
import com.hirelog.api.company.application.port.CompanySearchHits
import com.hirelog.api.company.application.port.CompanySearchPort
import org.opensearch.client.opensearch.OpenSearchClient
import org.opensearch.client.opensearch._types.Refresh
import org.opensearch.client.opensearch._types.SortOptions
import org.opensearch.client.opensearch._types.SortOrder
import org.opensearch.client.opensearch.core.BulkRequest
import org.opensearch.client.opensearch.core.SearchRequest
import org.springframework.stereotype.Component

@Component
class CompanyOpenSearchAdapter(
    private val client: OpenSearchClient,
) : CompanySearchPort {
    companion object {
        // index.max_result_window 기본값. 넘는 쪽은 OpenSearch 가 거부
        private const val MAX_WINDOW = 10_000
        private const val ID_PAGE_SIZE = 1_000
    }

    override fun search(
        keyword: String,
        criteria: CompanySearchCriteria,
        page: Int,
        size: Int,
    ): CompanySearchHits {
        val from = (page.toLong() * size).coerceAtMost((MAX_WINDOW - size).toLong()).toInt()
        val request =
            SearchRequest
                .Builder()
                .index(COMPANY_INDEX)
                .query(companyQuery(keyword.trim(), criteria))
                .from(from)
                .size(size)
                .trackTotalHits { it.enabled(true) }
                .source { s -> s.filter { it.includes(CompanyFields.ID) } }
                .sort(sortOf(keyword.isNotBlank()))
                .build()
        val hits = client.search(request, Map::class.java).hits()
        val total = hits.total().value()
        // 마지막 쪽 뒤는 빈 목록
        val isBeyond = page.toLong() * size >= total
        val ids = if (isBeyond) emptyList() else hits.hits().map { requireNotNull(it.id()).toLong() }
        return CompanySearchHits(ids, total)
    }

    private fun sortOf(byScore: Boolean): List<SortOptions> {
        val score = SortOptions.of { s -> s.score { it.order(SortOrder.Desc) } }
        val name = SortOptions.of { s -> s.field { it.field(CompanyFields.SORT_NAME).order(SortOrder.Asc) } }
        val id = SortOptions.of { s -> s.field { it.field(CompanyFields.ID).order(SortOrder.Asc) } }
        return listOfNotNull(score.takeIf { byScore }, name, id)
    }

    override fun save(company: CompanyDocument) {
        createIndexIfNotExists()
        client.index<Map<String, Any?>> {
            it
                .index(COMPANY_INDEX)
                .id(company.id.toString())
                .refresh(Refresh.True)
                .document(company.toSource())
        }
    }

    override fun replaceAll(read: () -> List<CompanyDocument>) {
        createIndexIfNotExists()
        val before = indexedIds()
        val companies = read()
        if (companies.isNotEmpty()) indexAll(companies)
        delete(before - companies.map { it.id.toString() }.toSet())
    }

    private fun createIndexIfNotExists() {
        if (client.indices().exists { it.index(COMPANY_INDEX) }.value()) return
        client.indices().create(createCompanyIndexRequest())
    }

    private fun indexedIds(): Set<String> {
        val ids = mutableSetOf<String>()
        var lastId: String? = null
        do {
            val page = idsAfter(lastId)
            ids += page
            lastId = page.lastOrNull()
        } while (page.size == ID_PAGE_SIZE)
        return ids
    }

    private fun idsAfter(lastId: String?): List<String> {
        val request =
            SearchRequest
                .Builder()
                .index(COMPANY_INDEX)
                .size(ID_PAGE_SIZE)
                .source { s -> s.filter { it.includes(CompanyFields.ID) } }
                .sort { s -> s.field { it.field(CompanyFields.ID).order(SortOrder.Asc) } }
        lastId?.let { request.searchAfter(it) }
        return client
            .search(request.build(), Map::class.java)
            .hits()
            .hits()
            .map { requireNotNull(it.id()) }
    }

    private fun indexAll(companies: List<CompanyDocument>) {
        val request = BulkRequest.Builder().index(COMPANY_INDEX).refresh(Refresh.True)
        companies.forEach { company ->
            request.operations { op -> op.index<Map<String, Any?>> { it.id(company.id.toString()).document(company.toSource()) } }
        }
        send(request.build())
    }

    // 다른 서버가 먼저 지운 문서는 오류가 아닌 not_found
    private fun delete(ids: Set<String>) {
        if (ids.isEmpty()) return
        val request = BulkRequest.Builder().index(COMPANY_INDEX).refresh(Refresh.True)
        ids.forEach { id -> request.operations { op -> op.delete { it.id(id) } } }
        send(request.build())
    }

    private fun send(request: BulkRequest) {
        val failed = client.bulk(request).items().filter { it.error() != null }
        check(failed.isEmpty()) { "company index failed. ids=${failed.map { it.id() }}" }
    }
}
