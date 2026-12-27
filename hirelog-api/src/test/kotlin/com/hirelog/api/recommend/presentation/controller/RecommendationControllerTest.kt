package com.hirelog.api.recommend.presentation.controller

import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.exception.GlobalExceptionHandler
import com.hirelog.api.common.exception.UnreadableBodyExceptionHandler
import com.hirelog.api.job.domain.type.JobGroup
import com.hirelog.api.member.domain.MemberRole
import com.hirelog.api.recommend.application.ranking.RecommendWeightService
import com.hirelog.api.recommend.application.ranking.RecommendationReader
import com.hirelog.api.recommend.application.ranking.port.RecommendationStore
import com.hirelog.api.recommend.domain.LearnedTaste
import com.hirelog.api.recommend.domain.PostingReason
import com.hirelog.api.recommend.domain.PostingScore
import com.hirelog.api.recommend.domain.RecommendCategory
import com.hirelog.api.recommend.domain.RecommendWeights
import com.hirelog.api.recommend.domain.TasteAccuracy
import com.hirelog.api.recommend.domain.TasteCheck
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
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
import java.time.LocalDateTime

@DisplayName("추천 점수와 비중 API 테스트")
class RecommendationControllerTest {
    private object LoggedInMember : HandlerMethodArgumentResolver {
        override fun supportsParameter(parameter: MethodParameter) = parameter.parameterType == AuthenticatedMember::class.java

        override fun resolveArgument(
            parameter: MethodParameter,
            container: ModelAndViewContainer?,
            request: NativeWebRequest,
            binderFactory: WebDataBinderFactory?,
        ) = AuthenticatedMember(7, MemberRole.USER)
    }

    private val store = mockk<RecommendationStore>(relaxed = true)
    private val mvc =
        MockMvcBuilders
            .standaloneSetup(RecommendationController(RecommendationReader(store, mockk()), RecommendWeightService(store)))
            .setCustomArgumentResolvers(LoggedInMember)
            .setControllerAdvice(GlobalExceptionHandler(), UnreadableBodyExceptionHandler())
            .build()

    private fun putWeights(body: String) =
        mvc.put("/api/recommendation/weights") {
            contentType = MediaType.APPLICATION_JSON
            accept = MediaType.APPLICATION_JSON
            content = body
        }

    @Test
    @DisplayName("본인의 점수로 단계와 카테고리 12개를 주고, 계산하지 않은 공고는 204를 준다")
    fun readsPosting() {
        val now = LocalDateTime.of(2026, 12, 27, 7, 40)
        val scores = mapOf(RecommendCategory.GROWTH to 1.0)
        every { store.findLatestTime(7) } returns now
        every { store.findWeights(7) } returns null
        every { store.findScores(7, now) } returns listOf(PostingScore(3, JobGroup.DEVELOPMENT, true, scores))
        every { store.findTaste(7, now) } returns null
        every { store.findReasons(7, now, listOf(3)) } returns mapOf(3L to PostingReason(emptyMap(), mapOf("isReady" to true)))

        mvc.get("/api/recommendation/postings/3") { accept = MediaType.APPLICATION_JSON }.andExpect {
            status { isOk() }
            jsonPath("$.level") { value("STRONG") }
            jsonPath("$.categories.length()") { value(12) }
            jsonPath("$.categories[0].category") { value("GROWTH") }
            jsonPath("$.categories[0].score") { value(1.0) }
            jsonPath("$.categories[1].score") { doesNotExist() }
            jsonPath("$.readiness.isReady") { value(true) }
        }
        mvc.get("/api/recommendation/postings/4").andExpect { status { isNoContent() } }
    }

    @Test
    @DisplayName("비중을 정한 적이 없으면 처음 비중을 준다")
    fun readsDefaultWeights() {
        every { store.findWeights(7) } returns null
        every { store.findLatestTime(7) } returns null

        mvc.get("/api/recommendation/weights") { accept = MediaType.APPLICATION_JSON }.andExpect {
            jsonPath("$.weights.GROWTH") { value(18) }
            jsonPath("$.defaults.PAY") { value(12) }
            jsonPath("$.learning") { doesNotExist() }
        }
    }

    @Test
    @DisplayName("배운 비중과 맞힌 정도를 정한 비중과 나눠서 준다")
    fun readsLearning() {
        val now = LocalDateTime.of(2026, 12, 27, 7, 40)
        val check = TasteCheck(TasteAccuracy(0.6), TasteAccuracy(0.9), null)
        every { store.findWeights(7) } returns null
        every { store.findLatestTime(7) } returns now
        every { store.findTaste(7, now) } returns LearnedTaste(45, true, mapOf(RecommendCategory.PAY to 0.13), 3.0, 8.0, check)

        mvc.get("/api/recommendation/weights") { accept = MediaType.APPLICATION_JSON }.andExpect {
            jsonPath("$.weights.PAY") { value(12) }
            jsonPath("$.learning.weights.PAY") { value(22) }
            jsonPath("$.learning.ratingCount") { value(45) }
            jsonPath("$.learning.isReverted") { value(false) }
            jsonPath("$.learning.check.learned.error") { value(0.6) }
        }
    }

    @Test
    @DisplayName("비중 12개를 모두 보내야 저장하고, 모르는 이름이나 음수는 400 을 준다")
    fun savesWeights() {
        val body = { pay: Int ->
            RecommendCategory.entries.joinToString(",", "{\"weights\":{", "}}") { "\"$it\":${if (it == RecommendCategory.PAY) pay else 5}" }
        }

        putWeights(body(30)).andExpect { status { isNoContent() } }
        verify { store.saveWeights(7, match<RecommendWeights> { it.values[RecommendCategory.PAY] == 30 }) }

        val withNull = body(3).replace("\"PAY\":3", "\"PAY\":null")
        val withFraction = body(3).replace("\"PAY\":3", "\"PAY\":5.9")
        val broken = listOf(withNull, withFraction, body(-1), "{\"weights\":{\"PAY\":3}}", body(3).replace("PAY", "MONEY"), "{}", "null")
        broken.forEach {
            putWeights(it).andExpect { status { isBadRequest() } }
        }
        verify(exactly = 1) { store.saveWeights(any(), any()) }
    }
}
