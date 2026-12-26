package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyRecord
import java.time.LocalDate

/** 모은 원본과 모은 날. 아직 모으지 못한 출처면 null */
internal data class CompanyPayload(
    val json: JsonNode,
    val collectedAt: LocalDate,
)

internal fun ObjectMapper.readPayload(
    company: CompanyRecord,
    source: CompanyDataSource,
): CompanyPayload? {
    val row = company.source(source)
    val payload = row?.payload
    val fetchedAt = row?.fetchedAt
    return if (payload == null || fetchedAt == null) null else CompanyPayload(readTree(payload), fetchedAt.toLocalDate())
}

/** 글자가 아니거나 비어 있으면 null. 다른 값으로 채우지 않음 */
internal fun JsonNode.textOrNull(): String? = if (isTextual) asText().trim().ifEmpty { null } else null

internal fun JsonNode.longOrNull(): Long? = if (isNumber) asLong() else null
