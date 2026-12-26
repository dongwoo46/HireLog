package com.hirelog.api.common.config.properties

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * MCP 서버가 로그인 없이 쓰는 계정
 *
 * 둘 중 하나라도 비면 MCP 키 인증은 꺼짐
 */
@ConfigurationProperties(prefix = "hirelog.mcp")
data class McpProperties(
    val serviceKey: String = "",
    val memberId: Long? = null
)
