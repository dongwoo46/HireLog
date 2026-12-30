package com.hirelog.api.auth.infra.careersync

import com.hirelog.api.common.config.properties.CareerSyncProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter

/** 동기화 경로 전용 체인. 로그인 토큰이나 MCP 표시로는 열리지 않음 */
@Configuration
class CareerSyncSecurityConfig {
    // 공용 체인보다 먼저 경로를 가져감
    @Bean
    @Order(1)
    fun careerSyncFilterChain(
        http: HttpSecurity,
        properties: CareerSyncProperties,
    ): SecurityFilterChain {
        http
            .securityMatcher("${CareerSyncKeyFilter.PATH_PREFIX}**")
            .csrf { it.disable() }
            .logout { it.disable() }
            .authorizeHttpRequests { it.anyRequest().hasRole(CareerSyncKeyFilter.ROLE) }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .exceptionHandling { handling ->
                handling.authenticationEntryPoint { _, response, _ ->
                    response.addHeader(HttpHeaders.WWW_AUTHENTICATE, "CareerSyncKey")
                    response.status = HttpStatus.UNAUTHORIZED.value()
                }
            }.addFilterBefore(CareerSyncKeyFilter(properties), UsernamePasswordAuthenticationFilter::class.java)
        return http.build()
    }
}
