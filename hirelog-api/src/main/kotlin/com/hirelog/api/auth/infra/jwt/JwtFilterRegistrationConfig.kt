package com.hirelog.api.auth.infra.jwt

import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * JWT 필터는 보안 체인 안에서만 실행
 *
 * @Component 필터의 서블릿 자동 등록을 두면 전용 체인의 인증을 로그인 쿠키가 덮어씀
 */
@Configuration
class JwtFilterRegistrationConfig {
    @Bean
    fun jwtServletRegistration(filter: JwtAuthenticationFilter): FilterRegistrationBean<JwtAuthenticationFilter> =
        FilterRegistrationBean(filter).apply { isEnabled = false }
}
