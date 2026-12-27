package com.hirelog.api.recommend.infra.persistence.jdbc

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonTypeRef
import com.hirelog.api.recommend.domain.EvenCheck
import com.hirelog.api.recommend.domain.LearnedTaste
import com.hirelog.api.recommend.domain.RecommendCategory
import com.hirelog.api.recommend.domain.TasteAccuracy
import com.hirelog.api.recommend.domain.TasteCheck
import org.springframework.jdbc.core.RowMapper
import java.sql.ResultSet

/** 수집기 taste_apply.py 가 남긴 recommend_model 한 행 */
class LearnedTasteRowMapper(
    private val objectMapper: ObjectMapper,
) : RowMapper<LearnedTaste> {
    companion object {
        private val SHIFTS = jacksonTypeRef<Map<RecommendCategory, Double>>()

        // 배우기 전보다 못 맞혀 쓰지 않은 것. RETIRED 는 그때는 쓰던 것
        private const val NOT_USED = "CANDIDATE"
    }

    override fun mapRow(
        row: ResultSet,
        rowNumber: Int,
    ): LearnedTaste {
        val parameters = objectMapper.readTree(row.getString("parameters"))
        val validation = objectMapper.readTree(row.getString("validation"))
        return LearnedTaste(
            ratingCount = row.getInt("sample_count"),
            isUsed = row.getString("status") != NOT_USED,
            weightShifts = objectMapper.convertValue(parameters.required("weightShifts"), SHIFTS),
            intercept = parameters.required("intercept").asDouble(),
            slope = parameters.required("slope").asDouble(),
            // 비교한 적이 없으면 빈 값
            check = if (validation.isEmpty) null else toCheck(validation),
        )
    }

    private fun toCheck(node: JsonNode): TasteCheck {
        val even = node.required("even")
        return TasteCheck(
            learned = accuracyOf(node, "learned"),
            start = accuracyOf(node, "start"),
            even = if (even.isNull) null else EvenCheck(accuracyOf(even, "learned"), accuracyOf(even, "start")),
        )
    }

    private fun accuracyOf(
        node: JsonNode,
        name: String,
    ) = TasteAccuracy(node.required(name).required("error").asDouble())
}
