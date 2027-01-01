package com.hirelog.api.job.infra.persistence.opensearch

import com.hirelog.api.common.exception.InvalidCursorException
import com.hirelog.api.common.logging.log
import com.hirelog.api.job.application.summary.port.JobSearchPort
import com.hirelog.api.job.application.summary.query.JobSummarySearchItem
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery.SortBy
import com.hirelog.api.job.application.summary.query.JobSummarySearchResult
import com.hirelog.api.job.application.summary.query.SearchCursor
import com.hirelog.api.job.domain.type.PostingStatus
import com.hirelog.api.job.infra.persistence.opensearch.JobSummaryIndexConstants.Fields
import com.hirelog.api.job.infra.persistence.opensearch.JobSummaryIndexConstants.INDEX_NAME
import com.hirelog.api.relation.application.memberjobsummary.port.MemberJobSummaryQuery
import org.opensearch.client.json.JsonData
import org.opensearch.client.opensearch.OpenSearchClient
import org.opensearch.client.opensearch._types.FieldValue
import org.opensearch.client.opensearch._types.OpenSearchException
import org.opensearch.client.opensearch._types.SortOptions
import org.opensearch.client.opensearch._types.SortOrder
import org.opensearch.client.opensearch._types.query_dsl.BoolQuery
import org.opensearch.client.opensearch._types.query_dsl.MatchQuery
import org.opensearch.client.opensearch._types.query_dsl.MultiMatchQuery
import org.opensearch.client.opensearch._types.query_dsl.Query
import org.opensearch.client.opensearch._types.query_dsl.RangeQuery
import org.opensearch.client.opensearch._types.query_dsl.TermsQuery
import org.opensearch.client.opensearch._types.query_dsl.TextQueryType
import org.opensearch.client.opensearch.core.SearchRequest
import org.opensearch.client.opensearch.core.SearchResponse
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * JobSummary OpenSearch 검색 쿼리 (Search After 무한스크롤)
 *
 * 페이징 전략:
 * - offset 방식(from) 제거 → search_after 커서 방식
 * - size+1 fetch로 hasNext 판별
 * - 커서: 마지막 히트의 sort 값을 Base64 JSON으로 인코딩
 *
 * 커서 검증:
 * - 잘못된 Base64/JSON → InvalidCursorException (400)
 * - sortBy와 cursor 타입 불일치 → InvalidCursorException (400)
 *
 * 정렬:
 * - 모든 sort에 id DESC tiebreaker 추가 (search_after 중복 방지)
 */
@Component
class JobSummaryOpenSearchQuery(
    private val openSearchClient: OpenSearchClient,
    private val memberJobSummaryQuery: MemberJobSummaryQuery,
) : JobSearchPort {
    companion object {
        private const val POPULAR_CANDIDATE_LIMIT = 800
        private const val TECH_STACK_CANDIDATE_LIMIT = 300

        // 색인이 한 번에 주는 가장 많은 건수(index.max_result_window 기본값)
        private const val MAX_IDS = 10_000
        private const val PREVIEW_LINES = 2
        private const val PREVIEW_LENGTH = 120
        private const val BULLETS = "•-*·ㆍ■●▪✓–"
        private val EMPTY_RESULT =
            JobSummarySearchResult(items = emptyList(), size = 0, hasNext = false, nextCursor = null)

        // mapToSearchItem 이 읽는 필드. 문서 전체는 벡터와 긴 본문까지 와서 800건에 34MB (지어낸 문서 실측)
        private val CARD_FIELDS =
            listOf(
                Fields.ID,
                Fields.BRAND_NAME,
                Fields.BRAND_POSITION_NAME,
                Fields.POSITION_CATEGORY_NAME,
                Fields.CAREER_TYPE,
                Fields.COMPANY_DOMAIN,
                Fields.COMPANY_SIZE,
                Fields.SUMMARY_TEXT,
                Fields.TECH_STACK_PARSED,
                Fields.TECH_STACK,
                Fields.POSITION_NAME,
                Fields.CAREER_YEARS,
                Fields.MIN_YEARS,
                Fields.MAX_YEARS,
                Fields.LOCATION,
                Fields.IS_REMOTE,
                Fields.RESPONSIBILITIES,
                Fields.REQUIRED_QUALIFICATIONS,
                Fields.CREATED_AT,
                Fields.POSTING_STATUS,
                Fields.CLOSED_DATE,
            )

        // 본문 일치 점수(BM25)보다 이름 일치가 위에 오는 크기
        private const val NAME_MATCH_BOOST = 100f
        private const val MAX_NAME_KEYWORD_LENGTH = 100
        private val WILDCARD_SYMBOL = Regex("[*?\\\\]")
        private val NAME_FIELDS =
            listOf(Fields.BRAND_NAME, Fields.COMPANY_NAME, Fields.POSITION_NAME, Fields.BRAND_POSITION_NAME)

        private val SEARCH_FIELDS =
            listOf(
                Fields.POSITION_NAME,
                "${Fields.POSITION_NAME}.${Fields.ENGLISH_SUFFIX}",
                Fields.BRAND_NAME,
                "${Fields.BRAND_NAME}.${Fields.ENGLISH_SUFFIX}",
                Fields.COMPANY_NAME,
                "${Fields.COMPANY_NAME}.${Fields.ENGLISH_SUFFIX}",
                Fields.BRAND_POSITION_NAME,
                "${Fields.BRAND_POSITION_NAME}.${Fields.ENGLISH_SUFFIX}",
                Fields.POSITION_CATEGORY_NAME,
                "${Fields.POSITION_CATEGORY_NAME}.${Fields.ENGLISH_SUFFIX}",
                Fields.SUMMARY_TEXT,
                "${Fields.SUMMARY_TEXT}.${Fields.ENGLISH_SUFFIX}",
                Fields.RESPONSIBILITIES,
                Fields.REQUIRED_QUALIFICATIONS,
                Fields.PREFERRED_QUALIFICATIONS,
                Fields.TECH_STACK,
                "${Fields.TECH_STACK}.${Fields.ENGLISH_SUFFIX}",
                Fields.IDEAL_CANDIDATE,
                Fields.KEY_CHALLENGES,
                Fields.TECHNICAL_CONTEXT,
            )
    }

    override fun search(query: JobSummarySearchQuery): JobSummarySearchResult {
        // cursor 존재 시 decode (실패 → InvalidCursorException)
        // sortBy 불일치 시 InvalidCursorException
        val cursor =
            query.cursor?.let { encoded ->
                SearchCursor.decode(encoded).also { validateCursorCompatibility(it, query.sortBy) }
            }

        if (query.postingIds.include?.isEmpty() == true) return EMPTY_RESULT

        if (query.sortBy == SortBy.SAVE_COUNT_DESC) {
            return searchBySaveCount(query, cursor as? SearchCursor.Popular)
        }

        val searchRequest = buildSearchRequest(query, cursor)

        val response = searchOrNull(searchRequest) ?: return EMPTY_RESULT
        val hits = response.hits().hits()

        val hasNext = hits.size > query.size
        val pageHits = if (hasNext) hits.dropLast(1) else hits

        val items =
            pageHits.mapNotNull { hit ->
                @Suppress("UNCHECKED_CAST")
                mapToSearchItem(hit.source() as? Map<String, Any?>)
            }

        val nextCursor =
            if (hasNext && pageHits.isNotEmpty()) {
                generateNextCursor(pageHits.last().sort(), query.sortBy)
            } else {
                null
            }

        return JobSummarySearchResult(
            items = items,
            size = items.size,
            hasNext = hasNext,
            nextCursor = nextCursor,
        )
    }

    /**
     * cursor 타입과 sortBy 일치 여부 검증
     *
     * - CreatedAt cursor + RELEVANCE sortBy → 불일치
     * - Relevance cursor + CREATED_AT_* sortBy → 불일치
     *
     * 불일치 시 InvalidCursorException (400)
     */
    private fun validateCursorCompatibility(
        cursor: SearchCursor,
        sortBy: SortBy,
    ) {
        val (type, expected) =
            when (cursor) {
                is SearchCursor.Popular -> "popular" to setOf(SortBy.SAVE_COUNT_DESC)
                is SearchCursor.Relevance -> "relevance" to setOf(SortBy.RELEVANCE)
                is SearchCursor.CreatedAt -> "createdAt" to setOf(SortBy.CREATED_AT_DESC, SortBy.CREATED_AT_ASC)
                is SearchCursor.Deadline -> "deadline" to setOf(SortBy.DEADLINE_ASC)
                is SearchCursor.Recommended -> "recommended" to setOf(SortBy.RECOMMENDED)
            }
        if (sortBy !in expected) {
            throw InvalidCursorException(
                "Cursor type '$type' is incompatible with sortBy=$sortBy. Expected sortBy=${expected.joinToString(" or ")}",
            )
        }
    }

    /** 색인이 아직 없으면 null */
    private fun searchOrNull(request: SearchRequest): SearchResponse<Map<*, *>>? =
        try {
            openSearchClient.search(request, Map::class.java)
        } catch (e: OpenSearchException) {
            if (e.error().type() != "index_not_found_exception") throw e
            log.warn("[OPENSEARCH_INDEX_NOT_FOUND] index={}", INDEX_NAME, e)
            null
        }

    private fun buildSearchRequest(
        query: JobSummarySearchQuery,
        cursor: SearchCursor?,
    ): SearchRequest {
        val builder =
            SearchRequest
                .Builder()
                .index(INDEX_NAME)
                .query(buildQuery(query))
                .size(query.size + 1)
                .source { source -> source.filter { it.includes(CARD_FIELDS) } }
                .sort(buildSort(query))

        if (cursor != null) {
            builder.searchAfter(buildSearchAfterValues(cursor))
        }

        return builder.build()
    }

    /**
     * search_after 값 목록 생성
     *
     * OpenSearch Java 클라이언트 API: searchAfter(List<String>)
     * - 숫자 필드: 문자열 표현 그대로 전달 (OpenSearch가 타입 강제)
     * - date 필드: epoch millis 문자열 → OpenSearch가 Long으로 해석
     */
    private fun buildSearchAfterValues(cursor: SearchCursor): List<String> =
        when (cursor) {
            is SearchCursor.CreatedAt -> {
                listOf(
                    cursor.createdAtMillis.toString(),
                    cursor.id.toString(),
                )
            }

            is SearchCursor.Deadline -> {
                listOf(cursor.closedDateMillis.toString(), cursor.id.toString())
            }

            is SearchCursor.Relevance -> {
                listOf(
                    cursor.score.toString(),
                    cursor.createdAtMillis.toString(),
                    cursor.id.toString(),
                )
            }

            // 검색이 아니라 부른 쪽이 줄 세움
            is SearchCursor.Popular, is SearchCursor.Recommended -> {
                emptyList()
            }
        }

    private fun buildIdQueries(query: JobSummarySearchQuery): List<Query> =
        listOf(
            Fields.BRAND_ID to query.brandIds,
            Fields.COMPANY_ID to query.companyIds,
            Fields.POSITION_ID to query.positionIds,
            Fields.BRAND_POSITION_ID to query.brandPositionIds,
            Fields.POSITION_CATEGORY_ID to query.positionCategoryIds,
        ).mapNotNull { (field, ids) -> ids?.takeIf { it.isNotEmpty() }?.let { buildLongTermsQuery(field, it) } }

    internal fun buildQuery(query: JobSummarySearchQuery): Query {
        val boolQuery = BoolQuery.Builder()

        if (!query.keyword.isNullOrBlank()) {
            boolQuery.should(buildKeywordQuery(query.keyword))
            boolQuery.minimumShouldMatch("1")
        }

        val filterQueries = mutableListOf<Query>()

        query.careerTypes
            ?.map { it.name }
            ?.takeIf { it.isNotEmpty() }
            ?.let { filterQueries += buildStringTermsQuery(Fields.CAREER_TYPE, it) }

        filterQueries += buildIdQueries(query)

        query.brandNames
            ?.takeIf { it.isNotEmpty() }
            ?.let { filterQueries += buildOrMatchQuery(Fields.BRAND_NAME, it) }

        query.positionNames
            ?.takeIf { it.isNotEmpty() }
            ?.let { filterQueries += buildStringTermsQuery("${Fields.POSITION_NAME}.${Fields.KEYWORD_SUFFIX}", it) }

        query.brandPositionNames
            ?.takeIf { it.isNotEmpty() }
            ?.let { filterQueries += buildOrMatchQuery(Fields.BRAND_POSITION_NAME, it) }

        // 낱말로 맞추면 Backend Engineer 가 Engineer 직무 전부를 찾음
        listOfNotNull(query.positionCategoryNames, query.jobGroup?.categoryNames)
            .filter { it.isNotEmpty() }
            .forEach { filterQueries += buildStringTermsQuery("${Fields.POSITION_CATEGORY_NAME}.${Fields.KEYWORD_SUFFIX}", it) }

        query.techStacks
            ?.takeIf { it.isNotEmpty() }
            ?.let { filterQueries += buildStringTermsQuery(Fields.TECH_STACK_PARSED, it) }

        query.companyDomains
            ?.takeIf { it.isNotEmpty() }
            ?.let { filterQueries += buildStringTermsQuery(Fields.COMPANY_DOMAIN, it) }

        query.companySizes
            ?.takeIf { it.isNotEmpty() }
            ?.let { filterQueries += buildStringTermsQuery(Fields.COMPANY_SIZE, it) }

        buildCreatedAtRangeQuery(query.createdFrom, query.createdTo)
            ?.let { filterQueries += it }

        query.postingStatus?.let { filterQueries += buildPostingStatusQuery(it) }

        filterQueries += PostingConditionClauses.of(query)

        if (filterQueries.isNotEmpty()) {
            filterQueries.forEach { boolQuery.filter(it) }
        }

        return if (query.keyword.isNullOrBlank() && filterQueries.isEmpty()) {
            Query.of { q -> q.matchAll { it } }
        } else {
            Query.of { q -> q.bool(boolQuery.build()) }
        }
    }

    /**
     * 등록일 범위 필터. 종료일은 그날을 포함하도록 다음날 0시 미만으로 건다.
     * 색인된 createdAt 과 같이 시간대 없는 값으로 비교한다.
     */
    private fun buildCreatedAtRangeQuery(
        from: LocalDate?,
        to: LocalDate?,
    ): Query? {
        if (from == null && to == null) return null

        val range = RangeQuery.Builder().field(Fields.CREATED_AT)
        from?.let { range.gte(JsonData.of(it.atStartOfDay().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))) }
        to?.let { range.lt(JsonData.of(it.plusDays(1).atStartOfDay().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))) }

        return Query.of { q -> q.range(range.build()) }
    }

    /** PostingStatus.isClosedOn 과 같은 조건. 값이 없는 옛 문서는 모집 중으로 나옴 */
    private fun buildPostingStatusQuery(status: PostingStatus): Query {
        val confirmed =
            Query.of { q ->
                // term 은 필드가 text 로 만들어진 색인에서 아무것도 못 찾음
                q.match { m -> m.field(Fields.POSTING_STATUS).query(FieldValue.of(PostingStatus.CLOSED.name)) }
            }
        val expired =
            Query.of { q ->
                q.range { r -> r.field(Fields.CLOSED_DATE).lt(JsonData.of(LocalDate.now().toString())) }
            }
        val builder = BoolQuery.Builder()
        when (status) {
            PostingStatus.OPEN -> builder.mustNot(confirmed, expired)
            PostingStatus.CLOSED -> builder.should(confirmed, expired).minimumShouldMatch("1")
        }
        return Query.of { q -> q.bool(builder.build()) }
    }

    private fun buildStringTermsQuery(
        field: String,
        values: List<String>,
    ): Query =
        Query.of { q ->
            q.terms(
                TermsQuery
                    .Builder()
                    .field(field)
                    .terms { t ->
                        t.value(values.map { FieldValue.of(it) })
                    }.build(),
            )
        }

    private fun buildLongTermsQuery(
        field: String,
        values: List<Long>,
    ): Query =
        Query.of { q ->
            q.terms(
                TermsQuery
                    .Builder()
                    .field(field)
                    .terms { t ->
                        t.value(values.map { FieldValue.of(it) })
                    }.build(),
            )
        }

    private fun buildOrMatchQuery(
        field: String,
        values: List<String>,
    ): Query {
        val builder = BoolQuery.Builder()
        values.forEach { value ->
            builder.should(
                Query.of { q ->
                    q.match(
                        MatchQuery
                            .Builder()
                            .field(field)
                            .query(FieldValue.of(value))
                            .build(),
                    )
                },
            )
        }
        builder.minimumShouldMatch("1")
        return Query.of { q -> q.bool(builder.build()) }
    }

    private fun buildKeywordQuery(keyword: String): Query {
        val text =
            Query.of { q ->
                q.multiMatch(
                    MultiMatchQuery
                        .Builder()
                        .query(keyword)
                        .fields(SEARCH_FIELDS)
                        .type(TextQueryType.BestFields)
                        .build(),
                )
            }
        return Query.of { q -> q.bool { it.should(listOf(text) + buildNameContainsQueries(keyword)).minimumShouldMatch("1") } }
    }

    /**
     * 회사명, 직무명의 일부 글자 일치. 형태소 분석으로는 낱말 가운데를 못 찾음
     *
     * 띄어쓰기를 뺀 검색어도 함께 비교. 색인된 keyword 를 그대로 써 재색인 없음
     */
    private fun buildNameContainsQueries(keyword: String): List<Query> {
        val trimmed = keyword.trim()
        // 긴 와일드카드는 OpenSearch 가 거절. 이름의 일부로 보기엔 긴 검색어는 본문 검색만
        if (trimmed.length > MAX_NAME_KEYWORD_LENGTH) return emptyList()
        return listOf(trimmed, trimmed.filterNot(Char::isWhitespace))
            .distinct()
            .flatMap { text ->
                val pattern = "*${text.replace(WILDCARD_SYMBOL) { "\\" + it.value }}*"
                NAME_FIELDS.map { field -> nameContains("$field.${Fields.KEYWORD_SUFFIX}", pattern) }
            }
    }

    private fun nameContains(
        field: String,
        pattern: String,
    ): Query =
        Query.of { q ->
            q.wildcard {
                it
                    .field(field)
                    .value(pattern)
                    .caseInsensitive(true)
                    .boost(NAME_MATCH_BOOST)
            }
        }

    /**
     * 정렬 옵션
     *
     * id DESC tiebreaker: 동일 createdAt/score에서 중복 없는 커서 보장
     */
    private fun buildSort(query: JobSummarySearchQuery): List<SortOptions> {
        val idTiebreaker =
            SortOptions.of { s ->
                s.field { f -> f.field(Fields.ID).order(SortOrder.Desc) }
            }

        return when (query.sortBy) {
            SortBy.SAVE_COUNT_DESC, SortBy.RECOMMENDED -> {
                listOf(
                    SortOptions.of { s -> s.field { f -> f.field(Fields.CREATED_AT).order(SortOrder.Desc) } },
                    idTiebreaker,
                )
            }

            SortBy.CREATED_AT_DESC -> {
                listOf(
                    SortOptions.of { s -> s.field { f -> f.field(Fields.CREATED_AT).order(SortOrder.Desc) } },
                    idTiebreaker,
                )
            }

            SortBy.CREATED_AT_ASC -> {
                listOf(
                    SortOptions.of { s -> s.field { f -> f.field(Fields.CREATED_AT).order(SortOrder.Asc) } },
                    idTiebreaker,
                )
            }

            SortBy.DEADLINE_ASC -> {
                listOf(
                    SortOptions.of { s -> s.field { f -> f.field(Fields.CLOSED_DATE).order(SortOrder.Asc) } },
                    idTiebreaker,
                )
            }

            SortBy.RELEVANCE -> {
                listOf(
                    SortOptions.of { s -> s.score { sc -> sc.order(SortOrder.Desc) } },
                    SortOptions.of { s -> s.field { f -> f.field(Fields.CREATED_AT).order(SortOrder.Desc) } },
                    idTiebreaker,
                )
            }
        }
    }

    /**
     * 마지막 히트의 sort 값으로 nextCursor 생성
     *
     * OpenSearch Java 클라이언트 API: hit.sort() → List<String>
     * - 파싱 실패(NumberFormatException, IndexOutOfBoundsException)는 try/catch 없이 전파
     * - 예상 외 응답 → 500으로 fail-fast (OpenSearch 매핑 오류 조기 감지)
     */
    private fun generateNextCursor(
        sortValues: List<String>,
        sortBy: SortBy,
    ): String? {
        if (sortValues.isEmpty()) return null

        return when (sortBy) {
            SortBy.SAVE_COUNT_DESC, SortBy.RECOMMENDED -> {
                null
            }

            SortBy.CREATED_AT_DESC, SortBy.CREATED_AT_ASC -> {
                val createdAtMillis = sortValues[0].toLong()
                val id = sortValues[1].toLong()
                SearchCursor.encode(SearchCursor.CreatedAt(createdAtMillis, id))
            }

            SortBy.DEADLINE_ASC -> {
                SearchCursor.encode(SearchCursor.Deadline(sortValues[0].toLong(), sortValues[1].toLong()))
            }

            SortBy.RELEVANCE -> {
                val score = sortValues[0].toDouble()
                val createdAtMillis = sortValues[1].toLong()
                val id = sortValues[2].toLong()
                SearchCursor.encode(SearchCursor.Relevance(score, createdAtMillis, id))
            }
        }
    }

    override fun findIds(query: JobSummarySearchQuery): List<Long> {
        if (query.postingIds.include?.isEmpty() == true) return emptyList()
        val hits = searchOrNull(newestFirst(buildQuery(query), MAX_IDS, listOf(Fields.ID)))?.hits()?.hits().orEmpty()
        if (hits.size == MAX_IDS) log.warn("[OPENSEARCH_IDS_TRUNCATED] limit={}", MAX_IDS)
        return hits.mapNotNull { (it.source()?.get(Fields.ID) as? Number)?.toLong() }
    }

    override fun searchTechStacks(
        keyword: String?,
        size: Int,
    ): List<String> {
        val normalized = keyword?.trim()?.takeIf { it.isNotEmpty() }
        val query = normalized?.let(::buildTechStackQuery) ?: Query.of { q -> q.matchAll { it } }
        val request = newestFirst(query, TECH_STACK_CANDIDATE_LIMIT, listOf(Fields.TECH_STACK_PARSED))
        val hits = searchOrNull(request)?.hits()?.hits().orEmpty()

        return hits
            .flatMap { (it.source()?.get(Fields.TECH_STACK_PARSED) as? List<*>).orEmpty() }
            .filterIsInstance<String>()
            .map { it.trim() }
            .filter { it.isNotEmpty() && (normalized == null || it.contains(normalized, ignoreCase = true)) }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(size.coerceIn(1, 100))
    }

    private fun buildTechStackQuery(keyword: String): Query {
        val builder = BoolQuery.Builder().minimumShouldMatch("1")
        listOf(Fields.TECH_STACK_PARSED, Fields.TECH_STACK).forEach { field ->
            builder.should { q -> q.match { m -> m.field(field).query(FieldValue.of(keyword)) } }
        }
        return Query.of { q -> q.bool(builder.build()) }
    }

    private fun newestFirst(
        query: Query,
        size: Int,
        fields: List<String>,
    ): SearchRequest =
        SearchRequest
            .Builder()
            .index(INDEX_NAME)
            .query(query)
            .size(size)
            .source { source -> source.filter { it.includes(fields) } }
            .sort(
                listOf(
                    SortOptions.of { s -> s.field { f -> f.field(Fields.CREATED_AT).order(SortOrder.Desc) } },
                    SortOptions.of { s -> s.field { f -> f.field(Fields.ID).order(SortOrder.Desc) } },
                ),
            ).build()

    private fun searchBySaveCount(
        query: JobSummarySearchQuery,
        cursor: SearchCursor.Popular?,
    ): JobSummarySearchResult {
        val request = newestFirst(buildQuery(query), POPULAR_CANDIDATE_LIMIT, CARD_FIELDS)
        val hits = searchOrNull(request)?.hits()?.hits().orEmpty()
        val candidates =
            hits.mapNotNull { hit ->
                @Suppress("UNCHECKED_CAST")
                mapToSearchItem(hit.source() as? Map<String, Any?>)
            }

        val saveCounts = memberJobSummaryQuery.countSavedByJobSummaryIds(candidates.map { it.id }.toSet())
        val sorted =
            candidates.sortedWith(
                compareByDescending<JobSummarySearchItem> { saveCounts[it.id] ?: 0L }
                    .thenByDescending { it.createdAt }
                    .thenByDescending { it.id },
            )

        val offset = cursor?.offset ?: 0
        val items = sorted.drop(offset).take(query.size)
        val nextOffset = offset + items.size
        val hasNext = nextOffset < sorted.size

        return JobSummarySearchResult(
            items = items,
            size = items.size,
            hasNext = hasNext,
            nextCursor = if (hasNext) SearchCursor.encode(SearchCursor.Popular(nextOffset)) else null,
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun mapToSearchItem(source: Map<String, Any?>?): JobSummarySearchItem? {
        if (source == null) return null

        return try {
            JobSummarySearchItem(
                id = (source[Fields.ID] as? Number)?.toLong() ?: return null,
                brandName = source[Fields.BRAND_NAME] as? String ?: "",
                brandPositionName = source[Fields.BRAND_POSITION_NAME] as? String,
                positionCategoryName = source[Fields.POSITION_CATEGORY_NAME] as? String ?: "",
                careerType = source[Fields.CAREER_TYPE] as? String ?: "UNKNOWN",
                companyDomain = source[Fields.COMPANY_DOMAIN] as? String,
                companySize = source[Fields.COMPANY_SIZE] as? String,
                summaryText = source[Fields.SUMMARY_TEXT] as? String ?: "",
                techStackParsed = source[Fields.TECH_STACK_PARSED] as? List<String> ?: singleTech(source[Fields.TECH_STACK]),
                positionName = source[Fields.POSITION_NAME] as? String,
                careerYears = source[Fields.CAREER_YEARS] as? String,
                minYears = (source[Fields.MIN_YEARS] as? Number)?.toInt(),
                maxYears = (source[Fields.MAX_YEARS] as? Number)?.toInt(),
                location = source[Fields.LOCATION] as? String,
                isRemote = source[Fields.IS_REMOTE] as? Boolean,
                responsibilityLines = firstLines(source[Fields.RESPONSIBILITIES]),
                requirementLines = firstLines(source[Fields.REQUIRED_QUALIFICATIONS]),
                createdAt = parseDateTime(source[Fields.CREATED_AT]),
                postingStatus = (source[Fields.POSTING_STATUS] as? String)?.let(PostingStatus::valueOf) ?: PostingStatus.OPEN,
                closedDate = (source[Fields.CLOSED_DATE] as? String)?.let(LocalDate::parse),
            )
        } catch (e: Exception) {
            log.warn("[OPENSEARCH_MAPPING_ERROR] Failed to map source: {}", e.message)
            null
        }
    }

    /** 기술이 하나뿐인 공고는 색인에 목록이 없음 */
    private fun singleTech(value: Any?): List<String>? = (value as? String)?.trim()?.takeIf { it.isNotEmpty() && ',' !in it }?.let(::listOf)

    private fun firstLines(value: Any?): List<String> =
        (value as? String)
            .orEmpty()
            .lineSequence()
            .map { it.trim().trimStart { it in BULLETS }.trim() }
            .filter(String::isNotEmpty)
            .take(PREVIEW_LINES)
            .map { it.take(PREVIEW_LENGTH) }
            .toList()

    private fun parseDateTime(value: Any?): LocalDateTime =
        when (value) {
            is String -> LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            is Number -> LocalDateTime.ofEpochSecond(value.toLong() / 1000, 0, java.time.ZoneOffset.UTC)
            else -> LocalDateTime.now()
        }
}
