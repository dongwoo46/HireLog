package com.hirelog.api.recommend.presentation.controller

import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.common.exception.BusinessErrorCode
import com.hirelog.api.common.exception.BusinessException
import com.hirelog.api.recommend.application.profile.CareerProfileService
import com.hirelog.api.recommend.application.profile.CareerProfileStatusView
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.io.IOException

/** 추천에 쓰는 커리어 파일. 본인 것만 올리고 날짜만 조회 */
@RestController
@RequestMapping("/api/member-career-profile")
class CareerProfileController(
    private val service: CareerProfileService,
) {
    companion object {
        // 줄 하나가 1KB. 지금 파일은 2,130줄에 2.1MB(2026-12-27)
        const val MAX_FILE_BYTES = 6 * 1024 * 1024
    }

    @GetMapping
    fun getStatus(
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<CareerProfileStatusView> = ResponseEntity.ok(service.getStatus(member.memberId))

    /** 본문을 객체로 받으면 크기를 재기 전에 메모리에 모두 올라가 직접 읽음 */
    @PutMapping(consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun save(
        request: HttpServletRequest,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        val file = readFile(request)
        if (file.size > MAX_FILE_BYTES) throw BusinessException(BusinessErrorCode.CAREER_PROFILE_TOO_LARGE)
        service.save(member.memberId, file)
        return ResponseEntity.noContent().build()
    }

    // 올리다 창을 닫은 요청. 서버 오류가 아님
    private fun readFile(request: HttpServletRequest): ByteArray =
        try {
            request.inputStream.readNBytes(MAX_FILE_BYTES + 1)
        } catch (e: IOException) {
            throw IllegalArgumentException("파일을 끝까지 받지 못했어요. 다시 올려 주세요.", e)
        }
}
