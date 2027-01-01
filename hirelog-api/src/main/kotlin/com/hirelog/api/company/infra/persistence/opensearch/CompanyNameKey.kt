package com.hirelog.api.company.infra.persistence.opensearch

private val LEGAL_FORM = Regex("주식회사|유한회사|\\(주\\)|\\(유\\)|㈜")
private val NOT_LETTER_OR_DIGIT = Regex("[^\\p{L}\\p{N}]")

/** 법인 표기, 띄어쓰기, 기호를 뺀 이름. 색인과 검색어에 같이 적용 */
internal fun companyNameKey(name: String): String =
    name
        .lowercase()
        .replace(LEGAL_FORM, "")
        .replace(NOT_LETTER_OR_DIGIT, "")
