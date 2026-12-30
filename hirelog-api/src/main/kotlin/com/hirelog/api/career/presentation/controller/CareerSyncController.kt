package com.hirelog.api.career.presentation.controller

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.career.application.CareerFile
import com.hirelog.api.career.application.CareerFileHash
import com.hirelog.api.career.application.CareerSyncPlan
import com.hirelog.api.career.application.CareerSyncService
import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.common.exception.BusinessErrorCode
import com.hirelog.api.common.exception.BusinessException
import com.hirelog.api.common.presentation.readBodyUpTo
import com.hirelog.api.recommend.application.profile.CareerProfileService
import com.hirelog.api.recommend.presentation.controller.CareerProfileController
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class CareerManifestReq(
    val files: List<CareerFileHash>,
)

data class CareerDocumentsReq(
    val files: List<CareerFile>,
)

/** 맥북 동기화 전용. 쓰기만 있고 원문을 내주지 않음 */
@RestController
@RequestMapping("/api/career-sync")
class CareerSyncController(
    private val service: CareerSyncService,
    private val profileService: CareerProfileService,
    private val objectMapper: ObjectMapper,
) {
    companion object {
        // nginx 기본 본문 한도 안
        const val MAX_BATCH_BYTES = 1024 * 1024
        private val SHA256 = Regex("[0-9a-f]{64}")
    }

    @PostMapping("/manifest", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun manifest(
        request: HttpServletRequest,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<CareerSyncPlan> {
        val files = read(request, CareerManifestReq::class.java).files
        require(files.all { it.path.isNotBlank() && SHA256.matches(it.sha256) }) { "파일 목록이 올바르지 않아요." }
        return ResponseEntity.ok(service.plan(member.memberId, files))
    }

    @PutMapping("/documents", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun documents(
        request: HttpServletRequest,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        val files = read(request, CareerDocumentsReq::class.java).files
        require(files.all { it.path.isNotBlank() }) { "파일 이름이 비었어요." }
        service.save(member.memberId, files)
        return ResponseEntity.noContent().build()
    }

    @PutMapping("/profile", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun profile(
        request: HttpServletRequest,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        val file = request.readBodyUpTo(CareerProfileController.MAX_FILE_BYTES)
        if (file.size > CareerProfileController.MAX_FILE_BYTES) {
            throw BusinessException(BusinessErrorCode.CAREER_PROFILE_TOO_LARGE)
        }
        profileService.save(member.memberId, file)
        return ResponseEntity.noContent().build()
    }

    // 원인 예외를 붙이면 오류 로그의 스택에 본문 조각이 남음
    @Suppress("SwallowedException")
    private fun <T : Any> read(
        request: HttpServletRequest,
        type: Class<T>,
    ): T {
        val body = request.readBodyUpTo(MAX_BATCH_BYTES)
        if (body.size > MAX_BATCH_BYTES) throw BusinessException(BusinessErrorCode.CAREER_SYNC_TOO_LARGE)
        return try {
            objectMapper.readValue(body, type)
        } catch (e: JsonProcessingException) {
            throw IllegalArgumentException("요청 형식이 올바르지 않아요. (${e.javaClass.simpleName})")
        }
    }
}
