package com.hirelog.api.job.application.summary.query

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonSubTypes
import com.fasterxml.jackson.annotation.JsonTypeInfo
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.hirelog.api.common.exception.InvalidCursorException
import com.hirelog.api.recommend.domain.RankKey
import com.hirelog.api.recommend.domain.RecommendCategory
import com.hirelog.api.recommend.domain.RecommendWeights
import java.time.LocalDateTime
import java.util.Base64

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type", include = JsonTypeInfo.As.PROPERTY)
@JsonSubTypes(
    JsonSubTypes.Type(value = SearchCursor.CreatedAt::class, name = "createdAt"),
    JsonSubTypes.Type(value = SearchCursor.Relevance::class, name = "relevance"),
    JsonSubTypes.Type(value = SearchCursor.Popular::class, name = "popular"),
    JsonSubTypes.Type(value = SearchCursor.Deadline::class, name = "deadline"),
    JsonSubTypes.Type(value = SearchCursor.Recommended::class, name = "recommended"),
)
sealed class SearchCursor {
    data class CreatedAt(
        val createdAtMillis: Long,
        val id: Long,
    ) : SearchCursor()

    data class Relevance(
        val score: Double,
        val createdAtMillis: Long,
        val id: Long,
    ) : SearchCursor()

    data class Popular(
        val offset: Int,
    ) : SearchCursor()

    data class Deadline(
        val closedDateMillis: Long,
        val id: Long,
    ) : SearchCursor()

    /** 첫 쪽을 읽은 순위표와 마지막으로 보인 공고의 자리 */
    data class Recommended(
        /** 이 시각까지의 점수로 줄 세움. 계산한 적이 없었으면 null */
        val asOf: String?,
        val weightValues: Map<RecommendCategory, Int>,
        val category: RecommendCategory?,
        val key: RankKey,
    ) : SearchCursor() {
        @get:JsonIgnore
        val computedUntil: LocalDateTime?
            get() = asOf?.let(LocalDateTime::parse)

        @get:JsonIgnore
        val weights: RecommendWeights
            get() = RecommendWeights(weightValues)

        init {
            // 고친 커서로 순위를 만들다 서버 오류가 나지 않게 읽을 때 확인
            require(computedUntil?.isAfter(LocalDateTime.now().plusDays(CLOCK_GAP_DAYS)) != true) { "asOf is in the future" }
            weights
        }
    }

    companion object {
        private val mapper = jacksonObjectMapper()

        // asOf 는 DB 의 시각이라 서버 시계와 조금 다를 수 있음
        private const val CLOCK_GAP_DAYS = 1L

        fun encode(cursor: SearchCursor): String {
            val json = mapper.writeValueAsString(cursor)
            return Base64
                .getUrlEncoder()
                .withoutPadding()
                .encodeToString(json.toByteArray(Charsets.UTF_8))
        }

        fun decode(encoded: String): SearchCursor =
            try {
                val json = Base64.getUrlDecoder().decode(encoded).toString(Charsets.UTF_8)
                mapper.readValue<SearchCursor>(json)
            } catch (e: Exception) {
                // 원문이 실린 메시지는 비중과 점수를 로그에 남김
                throw InvalidCursorException("Invalid cursor format: ${e.javaClass.simpleName}")
            }
    }
}
