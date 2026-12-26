package com.hirelog.api.common.config.security

import com.hirelog.api.auth.infra.jwt.JwtAuthenticationFilter
import com.hirelog.api.auth.infra.mcp.McpClientFilter
import com.hirelog.api.auth.infra.oauth.handler.OAuth2LoginSuccessHandler
import com.hirelog.api.auth.infra.oauth.repository.CookieOAuth2AuthorizationRequestRepository
import com.hirelog.api.auth.infra.oauth.user.CustomOAuth2UserService
import jakarta.servlet.DispatcherType
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.HttpStatusEntryPoint
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource
import org.springframework.security.web.util.matcher.RequestMatcher

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
class SecurityConfig(
    private val oAuth2LoginSuccessHandler: OAuth2LoginSuccessHandler,
    private val jwtAuthenticationFilter: JwtAuthenticationFilter,
    private val mcpClientFilter: McpClientFilter,
    // 중간상태 cookie에 저장
    private val authorizationRequestRepository: CookieOAuth2AuthorizationRequestRepository,
    private val customOAuth2UserService: CustomOAuth2UserService,
) {

    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {

        http
            // REST API + JWT 구조 → CSRF 비활성화
            .csrf { it.disable() }

            // CORS: Spring MVC 설정 사용
            .cors { }

            // 기본 인증 방식 비활성화
            .formLogin { it.disable() }
            .httpBasic { it.disable() }
            .logout { it.disable() }

            // OAuth2 Login (세션 ❌, 쿠키 기반 Authorization Request)
            .oauth2Login { oauth ->
                oauth
                    .authorizationEndpoint { endpoint ->
                        endpoint
                            .baseUri("/oauth2/authorization")
                            .authorizationRequestRepository(authorizationRequestRepository)
                    }
                    .redirectionEndpoint { redirection ->
                        redirection.baseUri("/login/oauth2/code/*")
                    }
                    .userInfoEndpoint { userInfo ->
                        userInfo.userService(customOAuth2UserService)
                    }
                    .successHandler(oAuth2LoginSuccessHandler)
            }

            // 인가 정책
            .authorizeHttpRequests { auth ->
                auth
                    // SSE / 비동기 재디스패치는 인증 컨텍스트가 없으므로 permitAll
                    .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()

                    .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                    // Actuator
                    .requestMatchers("/actuator/**").permitAll()
                    .requestMatchers("/error").permitAll()

                    // OAuth2 로그인 흐름
                    .requestMatchers(
                        "/oauth2/**",
                        "/login/oauth2/**"
                    ).permitAll()

                    // 공개 API
                    .requestMatchers(
                        "/api/health",
                        "/api/public/**"
                    ).permitAll()
                    .requestMatchers(RequestMatcher(McpClientFilter::isPostingRead)).permitAll()
                    .requestMatchers(
                        HttpMethod.GET,
                        "/api/job-summary/review/*",
                        "/api/job-summary/review/*/like",
                        "/api/boards",
                        "/api/boards/*",
                        "/api/boards/*/like",
                        "/api/boards/*/comments"
                    ).permitAll()
                    .requestMatchers(
                        HttpMethod.POST,
                        "/api/boards",
                        "/api/boards/*/comments"
                    ).permitAll()
                    .requestMatchers(
                        HttpMethod.PATCH,
                        "/api/boards/*",
                        "/api/boards/*/comments/*"
                    ).permitAll()
                    .requestMatchers(
                        HttpMethod.DELETE,
                        "/api/boards/*",
                        "/api/boards/*/comments/*"
                    ).permitAll()

                    // 회원가입 / 인증 관련 API
                    .requestMatchers(
                      "/api/auth/signup/**",
                      "/api/auth/login",
                      "/api/auth/password/**",
                      "/api/auth/refresh",
                      "/api/auth/logout"
                    ).permitAll()
                    .requestMatchers("/api/admin/**").hasRole("ADMIN")
                    .anyRequest().authenticated()
            }

            // 인증 상태를 세션에 저장하지 않음
            .sessionManagement {
                it.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            }

            // 인증 실패 시 401
            .exceptionHandling {
                it.authenticationEntryPoint(HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
            }

            // JWT 필터 (OAuth 이후 API 요청용)
            .addFilterBefore(
                jwtAuthenticationFilter,
                UsernamePasswordAuthenticationFilter::class.java
            )
            .addFilterBefore(
                mcpClientFilter,
                UsernamePasswordAuthenticationFilter::class.java
            )

        return http.build()
    }

    @Bean
    fun corsConfigurationSource(): CorsConfigurationSource {
        val configuration = CorsConfiguration()

        configuration.allowedOrigins = listOf(
            "http://localhost:5173",
            "https://hirelog.kro.kr"
        )
        configuration.allowedMethods = listOf(
            "GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"
        )
        configuration.allowedHeaders = listOf("*")
        configuration.allowCredentials = true

        val source = UrlBasedCorsConfigurationSource()
        source.registerCorsConfiguration("/**", configuration)
        return source
    }

    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder()
}
