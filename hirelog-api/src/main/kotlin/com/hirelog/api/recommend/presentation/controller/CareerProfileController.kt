package com.hirelog.api.recommend.presentation.controller

import com.fasterxml.jackson.databind.JsonNode
import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.recommend.application.profile.CareerProfileService
import com.hirelog.api.recommend.application.profile.CareerProfileStatusView
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 추천에 쓰는 커리어 파일. 본인 것만 올리고 날짜만 조회 */
@RestController
@RequestMapping("/api/member-career-profile")
class CareerProfileController(
    private val service: CareerProfileService,
) {
    @GetMapping
    fun getStatus(
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<CareerProfileStatusView> = ResponseEntity.ok(service.getStatus(member.memberId))

    @PutMapping
    fun save(
        @RequestBody file: JsonNode,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        service.save(member.memberId, file)
        return ResponseEntity.noContent().build()
    }
}
