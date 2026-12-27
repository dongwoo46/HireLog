package com.hirelog.api.job.infra.persistence.opensearch

import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.summary.payload.JobSummaryOutboxPayload.Companion.INDEX_VERSION
import com.hirelog.api.job.application.summary.port.JobSummaryCommand
import com.hirelog.api.job.domain.model.JobSummary
import com.hirelog.api.job.infra.persistence.opensearch.JobSummaryIndexConstants.Fields
import com.hirelog.api.job.infra.persistence.opensearch.JobSummaryIndexConstants.INDEX_NAME
import org.opensearch.client.json.JsonData
import org.opensearch.client.opensearch.OpenSearchClient
import org.opensearch.client.opensearch._types.SortOrder
import org.opensearch.client.opensearch.core.BulkRequest
import org.opensearch.client.opensearch.core.SearchRequest
import org.springframework.stereotype.Component

/**
 * 마감 여부나 공고 조건이 없는 옛 색인 문서를 DB 값으로 채움
 *
 * reindexAll 은 색인을 먼저 지우고 임베딩도 다시 만들어 쓰지 않음
 */
@Component
class JobSummaryPostingFieldsBackfill(
    private val openSearchClient: OpenSearchClient,
    private val summaryCommand: JobSummaryCommand,
) {
    companion object {
        private const val BATCH_SIZE = 200
    }

    /** @throws IllegalStateException 채우지 못한 문서가 있음. 나머지는 끝까지 채운 뒤 던짐 */
    fun run() {
        var filled = 0
        var failed = 0
        // 채우지 못한 문서에서 맴돌지 않게 번호 순으로 한 번만 훑음
        var ids = findMissingAfter(0)
        while (ids.isNotEmpty()) {
            val summaries = summaryCommand.findAllByIds(ids)
            val failedCount = update(summaries)
            failed += failedCount
            filled += summaries.size - failedCount
            ids = findMissingAfter(ids.last())
        }
        if (filled > 0) log.info("[OPENSEARCH_POSTING_FIELDS_FILLED] count={}", filled)
        check(failed == 0) { "posting fields not filled. count=$failed" }
    }

    private fun findMissingAfter(lastId: Long): List<Long> {
        val request =
            SearchRequest
                .Builder()
                .index(INDEX_NAME)
                .size(BATCH_SIZE)
                .source { s -> s.filter { it.includes(Fields.ID) } }
                .sort { s -> s.field { it.field(Fields.ID).order(SortOrder.Asc) } }
                .query { q ->
                    q.bool { b ->
                        b
                            .filter { f -> f.range { it.field(Fields.ID).gt(JsonData.of(lastId)) } }
                            .mustNot { m -> m.range { it.field(Fields.INDEX_VERSION).gte(JsonData.of(INDEX_VERSION)) } }
                    }
                }.build()
        return openSearchClient
            .search(request, Map::class.java)
            .hits()
            .hits()
            .mapNotNull { (it.source()?.get(Fields.ID) as? Number)?.toLong() }
    }

    /** @return 채우지 못한 문서 수 */
    private fun update(summaries: List<JobSummary>): Int {
        if (summaries.isEmpty()) return 0
        val request = BulkRequest.Builder().index(INDEX_NAME)
        summaries.forEach { summary ->
            request.operations { op ->
                op.update<Map<String, Any?>> { it.id(summary.id.toString()).document(fieldsOf(summary)) }
            }
        }
        val failed = openSearchClient.bulk(request.build()).items().filter { it.error() != null }
        if (failed.isNotEmpty()) {
            log.error("[OPENSEARCH_POSTING_FIELDS_FAILED] ids={}", failed.map { it.id() })
        }
        return failed.size
    }

    private fun fieldsOf(summary: JobSummary): Map<String, Any?> =
        mapOf(
            Fields.POSTING_STATUS to summary.postingStatus.name,
            Fields.CLOSED_DATE to summary.closedDate?.toString(),
            Fields.MIN_YEARS to summary.conditions.minYears,
            Fields.MAX_YEARS to summary.conditions.maxYears,
            Fields.LOCATION to summary.conditions.location,
            Fields.IS_REMOTE to summary.conditions.isRemote,
            Fields.INDEX_VERSION to INDEX_VERSION,
        )
}
