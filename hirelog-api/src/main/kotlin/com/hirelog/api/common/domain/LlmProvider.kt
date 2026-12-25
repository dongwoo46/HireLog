package com.hirelog.api.common.domain

enum class LlmProvider {
    GEMINI,
    OPENAI,
    OPENSEARCH,

    /** LLM 을 쓰지 않고 규칙으로 만든 결과 */
    NONE
}
