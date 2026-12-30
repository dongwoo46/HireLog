package com.hirelog.api.recommend.presentation.controller

import com.hirelog.api.career.application.CareerSyncService
import com.hirelog.api.common.config.JacksonConfig
import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.exception.GlobalExceptionHandler
import com.hirelog.api.common.exception.UnreadableBodyExceptionHandler
import com.hirelog.api.member.domain.MemberRole
import com.hirelog.api.recommend.application.profile.CareerProfileParser
import com.hirelog.api.recommend.application.profile.CareerProfileParserTest
import com.hirelog.api.recommend.application.profile.CareerProfileService
import com.hirelog.api.recommend.application.profile.port.CareerProfileStore
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import jakarta.servlet.http.HttpServletRequest
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.core.MethodParameter
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.put
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.support.WebDataBinderFactory
import org.springframework.web.context.request.NativeWebRequest
import org.springframework.web.method.support.HandlerMethodArgumentResolver
import org.springframework.web.method.support.ModelAndViewContainer
import java.io.IOException
import java.time.LocalDateTime

@DisplayName("커리어 파일 올리기 API 테스트")
class CareerProfileControllerTest {
    private object LoggedInMember : HandlerMethodArgumentResolver {
        override fun supportsParameter(parameter: MethodParameter) = parameter.parameterType == AuthenticatedMember::class.java

        override fun resolveArgument(
            parameter: MethodParameter,
            container: ModelAndViewContainer?,
            request: NativeWebRequest,
            binderFactory: WebDataBinderFactory?,
        ) = AuthenticatedMember(7, MemberRole.USER)
    }

    private val store = mockk<CareerProfileStore>(relaxed = true)
    private val service = CareerProfileService(store, CareerProfileParser(JacksonConfig().objectMapper()))
    private val syncService = mockk<CareerSyncService>()
    private val mvc =
        MockMvcBuilders
            .standaloneSetup(CareerProfileController(service, syncService))
            .setCustomArgumentResolvers(LoggedInMember)
            .setControllerAdvice(GlobalExceptionHandler(), UnreadableBodyExceptionHandler())
            .build()

    private fun upload(body: ByteArray) =
        mvc.put("/api/member-career-profile") {
            contentType = MediaType.APPLICATION_JSON
            accept = MediaType.APPLICATION_JSON
            content = body
        }

    @Test
    @DisplayName("맞는 파일은 본인 것으로 저장한다")
    fun saves() {
        upload(CareerProfileParserTest.profileBytes()).andExpect { status { isNoContent() } }

        verify { store.replace(7, any()) }
    }

    @Test
    @DisplayName("조회하면 마지막 동기화 시각을 함께 준다")
    fun returnsLastSyncedAt() {
        every { store.findStatus(7) } returns null
        every { syncService.findSyncedAt(7) } returns LocalDateTime.of(2026, 12, 30, 19, 0)

        mvc.get("/api/member-career-profile") { accept = MediaType.APPLICATION_JSON }.andExpect {
            status { isOk() }
            jsonPath("$.lastSyncedAt") { exists() }
        }
    }

    @Test
    @DisplayName("null, 빈 본문, 깨진 JSON 은 500 이 아니라 400 을 준다")
    fun rejectsBrokenBody() {
        listOf("null", "", "{", "[]").forEach { body ->
            upload(body.toByteArray()).andExpect { status { isBadRequest() } }
        }
    }

    @Test
    @DisplayName("올리다 연결이 끊긴 요청은 서버 오류로 남기지 않는다")
    fun rejectsInterruptedUpload() {
        val request = mockk<HttpServletRequest> { every { inputStream } throws IOException("reset") }

        assertThatThrownBy { CareerProfileController(service, syncService).save(request, AuthenticatedMember(7, MemberRole.USER)) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    @DisplayName("상한보다 큰 본문은 읽다가 멈추고 413 과 이유를 준다")
    fun rejectsLargeBody() {
        val padding = ByteArray(CareerProfileController.MAX_FILE_BYTES + 1) { ' '.code.toByte() }

        upload(padding).andExpect {
            status { isPayloadTooLarge() }
            jsonPath("$.message") { value("커리어 파일이 6MB보다 커요.") }
        }
        verify(exactly = 0) { store.replace(any(), any()) }
    }
}
