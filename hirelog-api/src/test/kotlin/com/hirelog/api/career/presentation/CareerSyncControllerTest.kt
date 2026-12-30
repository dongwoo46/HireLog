package com.hirelog.api.career.presentation

import com.hirelog.api.career.application.CareerSyncPlan
import com.hirelog.api.career.application.CareerSyncService
import com.hirelog.api.career.presentation.controller.CareerSyncController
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
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.core.MethodParameter
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.support.WebDataBinderFactory
import org.springframework.web.context.request.NativeWebRequest
import org.springframework.web.method.support.HandlerMethodArgumentResolver
import org.springframework.web.method.support.ModelAndViewContainer

@DisplayName("커리어 동기화 API 테스트")
class CareerSyncControllerTest {
    private object SyncMember : HandlerMethodArgumentResolver {
        override fun supportsParameter(parameter: MethodParameter) = parameter.parameterType == AuthenticatedMember::class.java

        override fun resolveArgument(
            parameter: MethodParameter,
            container: ModelAndViewContainer?,
            request: NativeWebRequest,
            binderFactory: WebDataBinderFactory?,
        ) = AuthenticatedMember(7, MemberRole.USER)
    }

    private val service = mockk<CareerSyncService>(relaxed = true)
    private val profileStore = mockk<CareerProfileStore>(relaxed = true)
    private val mapper = JacksonConfig().objectMapper()
    private val controller =
        CareerSyncController(service, CareerProfileService(profileStore, CareerProfileParser(mapper)), mapper)
    private val mvc =
        MockMvcBuilders
            .standaloneSetup(controller)
            .setCustomArgumentResolvers(SyncMember)
            .setControllerAdvice(GlobalExceptionHandler(), UnreadableBodyExceptionHandler())
            .build()

    private fun send(
        method: HttpMethod,
        path: String,
        body: ByteArray,
    ) = mvc.request(method, "/api/career-sync/$path") {
        contentType = MediaType.APPLICATION_JSON
        accept = MediaType.APPLICATION_JSON
        content = body
    }

    private val batchApis = listOf(HttpMethod.POST to "manifest", HttpMethod.PUT to "documents")

    @Test
    @DisplayName("null, 목록 속 null, 깨진 본문은 500 이 아니라 400 이다")
    fun rejectsBrokenBody() {
        val bodies =
            listOf("null", "", "{", "[]", """{"files":[null]}""").map { it.toByteArray() } +
                byteArrayOf(0, 0, 0, 123, 1, 2)

        batchApis.forEach { (method, path) ->
            bodies.forEach { send(method, path, it).andExpect { status { isBadRequest() } } }
        }
    }

    @Test
    @DisplayName("목록에 null 이 섞여 거절해도 응답에 파일 이름이 없다")
    fun hidesPathsOnNullItem() {
        val body = """{"files":[{"kind":"CAREER_LOG","path":"entries/hidden-name.md","sha256":"abc"},null]}"""

        send(HttpMethod.POST, "manifest", body.toByteArray()).andExpect {
            status { isBadRequest() }
            content { string(not(containsString("hidden-name"))) }
        }
    }

    @Test
    @DisplayName("1MB 를 넘는 요청은 413 이다")
    fun rejectsTooLarge() {
        batchApis.forEach { (method, path) ->
            send(method, path, ByteArray(1024 * 1024 + 1) { 32 }).andExpect { status { isPayloadTooLarge() } }
        }
    }

    @Test
    @DisplayName("해시 형식이 틀린 목록은 400 이다")
    fun rejectsBadHash() {
        val body = """{"files":[{"kind":"CAREER_LOG","path":"a.md","sha256":"abc"}]}"""

        send(HttpMethod.POST, "manifest", body.toByteArray()).andExpect { status { isBadRequest() } }
    }

    @Test
    @DisplayName("맞는 목록과 묶음은 본인 것으로 처리한다")
    fun handlesValidRequests() {
        every { service.plan(7, any()) } returns CareerSyncPlan(emptyList(), 0)

        send(HttpMethod.POST, "manifest", """{"files":[]}""".toByteArray()).andExpect { status { isOk() } }
        send(HttpMethod.PUT, "documents", """{"files":[]}""".toByteArray()).andExpect { status { isNoContent() } }

        verify { service.save(7, emptyList()) }
    }

    @Test
    @DisplayName("잘못된 커리어 파일은 거절하고 앞 값을 그대로 둔다")
    fun keepsProfileOnBrokenFile() {
        send(HttpMethod.PUT, "profile", "{".toByteArray()).andExpect { status { isBadRequest() } }
        verify(exactly = 0) { profileStore.replace(any(), any()) }

        send(HttpMethod.PUT, "profile", CareerProfileParserTest.profileBytes()).andExpect { status { isNoContent() } }
        verify { profileStore.replace(7, any()) }
    }
}
