package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyFinanceView
import org.slf4j.LoggerFactory
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

private val log = LoggerFactory.getLogger("com.hirelog.api.company.application.CompanyPayload")
private val MAX_AMOUNT = Long.MAX_VALUE.toBigDecimal()

/** 전자공시가 빈 칸에 적는 글자 */
internal const val BLANK = "-"

internal val LATEST_CONSOLIDATED_FIRST =
    compareByDescending(CompanyFinanceView::baseDate).thenByDescending { it.consolidated == true }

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

/** 금액과 인원이 글자로 옴. 소수 아래는 버리고, 읽지 못하면 비우고 기록 */
internal fun JsonNode.amountOrNull(): Long? {
    val raw = textOrNull()?.takeIf { it != BLANK } ?: return null
    val amount = raw.replace(",", "").toBigDecimalOrNull()?.takeIf { it.abs() <= MAX_AMOUNT }
    if (amount == null) log.warn("[COMPANY_AMOUNT_UNREADABLE] raw={}", raw)
    return amount?.toLong()
}

/** 예: 20251231. 읽지 못하면 비우고 기록 */
internal fun dateOrNull(raw: String): LocalDate? =
    try {
        LocalDate.parse(raw, DateTimeFormatter.BASIC_ISO_DATE)
    } catch (e: DateTimeParseException) {
        log.warn("[COMPANY_DATE_UNREADABLE] raw={}", raw, e)
        null
    }
