package com.hirelog.api.recommend.presentation.controller

import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.recommend.application.ranking.RecommendWeightService
import com.hirelog.api.recommend.application.ranking.RecommendationReader
import com.hirelog.api.recommend.application.ranking.RecommendationView
import com.hirelog.api.recommend.domain.RecommendCategory
import com.hirelog.api.recommend.domain.RecommendWeights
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
)

data class RecommendWeightsReq(
    val weights: Map<RecommendCategory, Int>,
)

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
        RecommendationView.of(reader.readLatest(member.memberId), jobSummaryId)?.let { ResponseEntity.ok(it) }
            ?: ResponseEntity.noContent().build()

    @GetMapping("/weights")
    fun getWeights(
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<RecommendWeightsRes> =
        ResponseEntity.ok(RecommendWeightsRes(weightService.get(member.memberId).values, RecommendWeights.DEFAULT.values))

    @PutMapping("/weights")
    fun saveWeights(
        @RequestBody request: RecommendWeightsReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        weightService.save(member.memberId, RecommendWeights(request.weights))
        return ResponseEntity.noContent().build()
    }
}
