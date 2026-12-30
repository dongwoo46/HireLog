package com.hirelog.api.recommend.presentation.controller

import com.hirelog.api.career.application.CareerSyncService
import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.common.exception.BusinessErrorCode
import com.hirelog.api.common.presentation.readBodyUpTo
import com.hirelog.api.recommend.application.profile.CareerProfileService
import com.hirelog.api.recommend.application.profile.CareerProfileStatusView
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 추천에 쓰는 커리어 파일. 본인 것만 올리고 날짜만 조회 */
@RestController
@RequestMapping("/api/member-career-profile")
class CareerProfileController(
    private val service: CareerProfileService,
    private val syncService: CareerSyncService,
) {
    companion object {
        // 줄 하나가 1KB. 지금 파일은 2,130줄에 2.1MB(2026-12-27)
        const val MAX_FILE_BYTES = 6 * 1024 * 1024
    }

    @GetMapping
    fun getStatus(
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<CareerProfileStatusView> =
        ResponseEntity.ok(
            service.getStatus(member.memberId).copy(lastSyncedAt = syncService.findSyncedAt(member.memberId)),
        )

    @PutMapping(consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun save(
        request: HttpServletRequest,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        val file = request.readBodyUpTo(MAX_FILE_BYTES, BusinessErrorCode.CAREER_PROFILE_TOO_LARGE)
        service.save(member.memberId, file)
        return ResponseEntity.noContent().build()
    }
}
