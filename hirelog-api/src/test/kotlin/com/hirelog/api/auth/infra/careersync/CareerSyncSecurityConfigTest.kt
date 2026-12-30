package com.hirelog.api.auth.infra.careersync

import com.hirelog.api.common.config.properties.CareerSyncProperties
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.http.ResponseEntity
import org.springframework.mock.web.MockServletContext
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext
import org.springframework.web.servlet.config.annotation.EnableWebMvc
import java.util.Base64

@DisplayName("커리어 동기화 경로 인증 테스트")
class CareerSyncSecurityConfigTest {
    @RestController
    class StubController {
        @PostMapping("/api/career-sync/manifest")
        fun manifest(): ResponseEntity<Void> = ResponseEntity.ok().build()
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import(CareerSyncSecurityConfig::class, StubController::class)
    class TestConfig {
        @Bean
        fun properties() = CareerSyncProperties(7L, "0123456789abcdef0123456789abcdef", Base64.getEncoder().encodeToString(ByteArray(32)))
    }

    private fun send(key: String?): Int {
        val context = AnnotationConfigWebApplicationContext()
        context.servletContext = MockServletContext()
        context.register(TestConfig::class.java)
        context.refresh()
        return context.use {
            MockMvcBuilders
                .webAppContextSetup(it)
                .apply<DefaultMockMvcBuilder>(springSecurity())
                .build()
                .post("/api/career-sync/manifest") { if (key != null) header(CareerSyncKeyFilter.HEADER, key) }
                .andReturn()
                .response
                .status
        }
    }

    @Test
    @DisplayName("맞는 키만 통과하고 키가 없거나 틀리면 401 이다")
    fun opensOnlyWithKey() {
        assertThat(send("0123456789abcdef0123456789abcdef")).isEqualTo(200)
        assertThat(send(null)).isEqualTo(401)
        assertThat(send("wrong-key")).isEqualTo(401)
    }
}
