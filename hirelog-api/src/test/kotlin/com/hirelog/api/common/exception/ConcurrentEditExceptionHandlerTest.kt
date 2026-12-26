package com.hirelog.api.common.exception

import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@DisplayName("동시 수정 충돌 응답 테스트")
class ConcurrentEditExceptionHandlerTest {
    @RestController
    class ConflictingController {
        @GetMapping("/conflict")
        fun conflict(): String = throw OptimisticLockingFailureException("stale")
    }

    @Test
    @DisplayName("전역 처리기가 함께 있어도 500 이 아니라 409 를 준다")
    fun returnsConflict() {
        MockMvcBuilders
            .standaloneSetup(ConflictingController())
            .setControllerAdvice(GlobalExceptionHandler(), ConcurrentEditExceptionHandler())
            .build()
            .get("/conflict") { accept(MediaType.APPLICATION_JSON) }
            .andExpect {
                status { isConflict() }
                jsonPath("$.error") { value("CONCURRENT_EDIT") }
            }
    }
}
