package com.hirelog.api.recommend.presentation.controller

import com.fasterxml.jackson.annotation.JsonProperty
import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.recommend.application.ranking.RecommendWeightService
import com.hirelog.api.recommend.application.ranking.RecommendationReader
import com.hirelog.api.recommend.application.ranking.RecommendationView
import com.hirelog.api.recommend.domain.RecommendCategory
import com.hirelog.api.recommend.domain.RecommendWeights
import com.hirelog.api.recommend.domain.TasteCheck
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class RecommendWeightsRes(
    val weights: Map<RecommendCategory, Int>,
    /** 바꾸기 전의 비중 */
    val defaults: Map<RecommendCategory, Int>,
    /** 배운 적이 없으면 null */
    val learning: RecommendLearningRes?,
)

data class RecommendLearningRes(
    val ratingCount: Int,
    /** 다음 별점을 배우기 전보다 못 맞혀 처음 점수로 되돌렸는지 */
    @get:JsonProperty("isReverted")
    val isReverted: Boolean,
    /** 배운 것까지 더해 실제로 쓰는 비중 */
    val weights: Map<RecommendCategory, Int>,
    val check: TasteCheck?,
)

data class RecommendWeightsReq(
    /** Int 로 받으면 null 은 걸러지지 않고 소수는 말없이 잘려 여기서 확인 */
    val weights: Map<RecommendCategory, Double?>,
) {
    fun toWeights() =
        RecommendWeights(
            weights.mapValues { (category, weight) ->
                require(weight != null && weight % 1 == 0.0) { "$category 의 비중을 정수로 적어 주세요." }
                weight.toInt()
            },
        )
}

/** 추천 점수와 비중. 본인 것만 읽고 바꿈. 로그인 없이 열린 MCP 에는 싣지 않음 */
@RestController
@RequestMapping("/api/recommendation")
class RecommendationController(
    private val reader: RecommendationReader,
    private val weightService: RecommendWeightService,
) {
    /** 아직 계산하지 않은 공고면 204 */
    @GetMapping("/postings/{jobSummaryId}")
    fun getPosting(
        @PathVariable jobSummaryId: Long,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<RecommendationView> =
        reader.readView(member.memberId, jobSummaryId)?.let { ResponseEntity.ok(it) }
            ?: ResponseEntity.noContent().build()

    @GetMapping("/weights")
    fun getWeights(
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<RecommendWeightsRes> {
        val chosen = weightService.get(member.memberId)
        val learning =
            reader.findTaste(member.memberId)?.let {
                RecommendLearningRes(it.ratingCount, !it.isUsed, it.adjust(chosen).values, it.check)
            }
        return ResponseEntity.ok(RecommendWeightsRes(chosen.values, RecommendWeights.DEFAULT.values, learning))
    }

    @PutMapping("/weights")
    fun saveWeights(
        @RequestBody request: RecommendWeightsReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        weightService.save(member.memberId, request.toWeights())
        return ResponseEntity.noContent().build()
    }
}
