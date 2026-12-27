package com.hirelog.api.common.exception

import com.hirelog.api.relation.application.jobpreference.JobPreference
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

@DisplayName("읽을 수 없는 본문 응답 테스트")
class UnreadableBodyHandlerTest {
    @RestController
    class PreferenceController {
        @PostMapping("/preference")
        fun save(
            @RequestBody preference: JobPreference,
        ): JobPreference = preference
    }

    @ParameterizedTest
    @ValueSource(strings = ["{", """{"baseSalary":-1}""", """{"wantedDomains":["NOPE"]}"""])
    @DisplayName("깨진 본문과 범위를 벗어난 값은 500 이 아니라 400 을 준다")
    fun returnsBadRequest(body: String) {
        MockMvcBuilders
            .standaloneSetup(PreferenceController())
            .setControllerAdvice(GlobalExceptionHandler(), UnreadableBodyExceptionHandler())
            .build()
            .post("/preference") {
                contentType = MediaType.APPLICATION_JSON
                accept = MediaType.APPLICATION_JSON
                content = body
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.message") { value("요청 본문이 올바르지 않습니다.") }
            }
    }
}
