package com.hirelog.api.common.config.properties

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * MCP 서버가 로그인 없이 쓰는 계정
 *
 * 비면 로그인 없는 등록과 내 목록은 꺼짐
 */
@ConfigurationProperties(prefix = "hirelog.mcp")
data class McpProperties(
    val memberId: Long? = null
)
