package com.hirelog.api.job.infra.persistence.opensearch

import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery.SortBy
import com.hirelog.api.job.infra.persistence.opensearch.JobSummaryIndexConstants.Fields
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.opensearch.client.opensearch.OpenSearchClient
import org.opensearch.client.opensearch.core.SearchRequest
import org.opensearch.client.opensearch.core.SearchResponse

class JobSummarySourceFieldsTest {
    private val request = slot<SearchRequest>()
    private val client =
        mockk<OpenSearchClient> {
            every { search(capture(request), Map::class.java) } returns mockk<SearchResponse<Map<*, *>>>(relaxed = true)
        }
    private val searchQuery = JobSummaryOpenSearchQuery(client, mockk(relaxed = true))

    private fun requestedFields(): List<String> =
        request.captured
            .source()
            ?.filter()
            ?.includes()
            .orEmpty()

    @Test
    fun `목록 검색은 카드에 쓰는 필드만 읽는다`() {
        listOf(SortBy.CREATED_AT_DESC, SortBy.SAVE_COUNT_DESC).forEach { sortBy ->
            searchQuery.search(JobSummarySearchQuery(sortBy = sortBy))

            assertThat(requestedFields())
                .describedAs(sortBy.name)
                .contains(Fields.ID, Fields.SUMMARY_TEXT)
                .doesNotContain(Fields.EMBEDDING_VECTOR, Fields.CONSIDERATIONS)
        }
    }

    @Test
    fun `기술 후보는 기술 목록만 읽는다`() {
        searchQuery.searchTechStacks("Kot", 10)

        assertThat(requestedFields()).containsExactly(Fields.TECH_STACK_PARSED)
    }
}
