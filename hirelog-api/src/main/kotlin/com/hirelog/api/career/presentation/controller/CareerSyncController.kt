package com.hirelog.api.career.presentation.controller

import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.career.application.CareerFile
import com.hirelog.api.career.application.CareerFileHash
import com.hirelog.api.career.application.CareerSyncPlan
import com.hirelog.api.career.application.CareerSyncService
import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.common.exception.BusinessErrorCode
import com.hirelog.api.common.presentation.readBodyUpTo
import com.hirelog.api.recommend.application.profile.CareerProfileService
import com.hirelog.api.recommend.presentation.controller.CareerProfileController
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.http.server.ServletServerHttpRequest
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.io.IOException

data class CareerManifestReq(
    val files: List<CareerFileHash?>,
)

data class CareerDocumentsReq(
    val files: List<CareerFile?>,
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
        val files = read(request, CareerManifestReq::class.java).files.withoutNulls()
        require(files.all { it.path.isNotBlank() && SHA256.matches(it.sha256) }) { "파일 목록이 올바르지 않아요." }
        return ResponseEntity.ok(service.plan(member.memberId, files))
    }

    @PutMapping("/documents", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun documents(
        request: HttpServletRequest,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        val files = read(request, CareerDocumentsReq::class.java).files.withoutNulls()
        require(files.all { it.path.isNotBlank() }) { "파일 이름이 비었어요." }
        service.save(member.memberId, files)
        return ResponseEntity.noContent().build()
    }

    @PutMapping("/profile", consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun profile(
        request: HttpServletRequest,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        val file =
            request.readBodyUpTo(CareerProfileController.MAX_FILE_BYTES, BusinessErrorCode.CAREER_PROFILE_TOO_LARGE)
        profileService.save(member.memberId, file)
        return ResponseEntity.noContent().build()
    }

    // requireNoNulls 의 예외 문구에는 목록 전체(파일 경로 포함)가 실림
    private fun <T : Any> List<T?>.withoutNulls(): List<T> {
        require(all { it != null }) { "파일 목록에 빈 항목이 있어요." }
        return filterNotNull()
    }

    private fun <T : Any> read(
        request: HttpServletRequest,
        type: Class<T>,
    ): T {
        val body = request.readBodyUpTo(MAX_BATCH_BYTES, BusinessErrorCode.CAREER_SYNC_TOO_LARGE)
        val parsed: T? =
            try {
                // readValue(body, type) 은 본문 null 에서 NPE
                objectMapper.readerFor(type).readValue<T?>(body)
            } catch (e: IOException) {
                // 전용 핸들러는 원인 종류만 남김. 메시지에는 본문 조각이 실림
                throw HttpMessageNotReadableException("본문 해석 실패", e, ServletServerHttpRequest(request))
            }
        return requireNotNull(parsed) { "요청 본문이 비었어요." }
    }
}
