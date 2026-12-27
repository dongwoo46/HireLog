package com.hirelog.api.recommend.presentation.controller

import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.recommend.application.compute.RecommendComputeService
import com.hirelog.api.recommend.application.compute.RecommendComputeView
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** «지금 계산». 본인 것만 누르고 상태를 봄 */
@RestController
@RequestMapping("/api/recommendation/compute")
class RecommendComputeController(
    private val service: RecommendComputeService,
) {
    @GetMapping
    fun get(
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<RecommendComputeView> = ResponseEntity.ok(service.read(member.memberId))

    /** 계산은 뒤에서 하므로 202. 이미 기다리거나 계산 중이면 그 상태를 줌 */
    @PostMapping
    fun request(
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<RecommendComputeView> = ResponseEntity.accepted().body(service.request(member.memberId))
}
