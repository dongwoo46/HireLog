package com.hirelog.api.company.infra.external.nps

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.common.exception.BusinessErrorCode
import com.hirelog.api.common.exception.BusinessException
import com.hirelog.api.common.logging.log
import com.hirelog.api.company.application.port.PensionWorkplaceClient
import com.hirelog.api.company.application.port.PensionWorkplaceRow
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.WebClientException
import org.springframework.web.reactive.function.client.WebClientResponseException

/**
 * 공공데이터포털의 국민연금 가입 사업장 조회(3046071). 응답 해석은 수집기(gov_client.py)와 같음
 *
 * 주의: 요청 주소에 인증키가 들어감. 예외와 로그에 주소나 원인 예외를 남기지 않음
 */
@Component
class NpsWorkplaceClient(
    @Qualifier("dataGoKrWebClient")
    private val webClient: WebClient,
    private val objectMapper: ObjectMapper,
    @Value("\${data-go-kr.key:}") private val key: String,
) : PensionWorkplaceClient {
    companion object {
        private const val PATH = "/B552015/NpsBplcInfoInqireServiceV2/getBassInfoSearchV2"

        // 수집기가 다 읽는 범위와 같음. 검색에 나온 회사는 수집기도 읽을 수 있어야 함
        private const val PAGE_SIZE = 100
        private const val MAX_PAGES = 5
        private const val BUSINESS_NO_LENGTH = 6
        private const val OK = "00"
        private const val JOINED = "1"
        private val FIELDS = listOf("dataCrtYm", "wkplNm", "bzowrRgstNo", "wkplRoadNmDtlAddr", "wkplJnngStcd")
    }

    private data class Page(
        val total: Int,
        val rows: List<PensionWorkplaceRow>,
    )

    override fun find(name: String): List<PensionWorkplaceRow>? {
        if (key.isBlank()) throw unavailable("DATA_GO_KR_KEY is empty")
        val rows = mutableListOf<PensionWorkplaceRow>()
        var total = 0
        for (number in 1..MAX_PAGES) {
            val page = read(name, number)
            total = maxOf(total, page.total)
            if (total > PAGE_SIZE * MAX_PAGES) return null
            rows += page.rows
            if (page.rows.isEmpty() || rows.size >= total) break
        }
        // 일부만 보고 «없음» 이나 «하나뿐» 으로 보이지 않기 위함
        if (rows.size < total) throw unavailable("${rows.size} of $total rows")
        return rows
    }

    private fun read(
        name: String,
        number: Int,
    ): Page {
        val response = parse(fetch(name, number)).path("response")
        val code = response.path("header").path("resultCode").asText()
        val total = response.path("body").path("totalCount")
        if (code != OK) throw unavailable("resultCode=$code")
        if (!total.isNumber && !total.isTextual) throw unavailable("missing totalCount")
        // 결과가 없으면 items 가 빈 문자열, 한 건이면 목록이 아닐 수 있음
        val item = response.path("body").path("items").path("item")
        val items = if (item.isObject) listOf(item) else item.toList()
        return Page(total.asInt(), items.map(::rowOf))
    }

    // 원인 예외의 메시지에 인증키가 든 주소가 있어 이어 붙이지 않음
    @Suppress("SwallowedException")
    private fun fetch(
        name: String,
        number: Int,
    ): String =
        try {
            webClient
                .get()
                .uri {
                    it
                        .path(PATH)
                        .queryParam("serviceKey", "{key}")
                        .queryParam("dataType", "json")
                        .queryParam("pageNo", number)
                        .queryParam("numOfRows", PAGE_SIZE)
                        .queryParam("wkplNm", "{name}")
                        .build(key, name)
                }.retrieve()
                .bodyToMono(String::class.java)
                .block()
                .orEmpty()
        } catch (e: WebClientException) {
            val status = (e as? WebClientResponseException)?.statusCode?.value()
            throw unavailable("${e.javaClass.simpleName} status=$status")
        }

    // 키와 한도 오류는 JSON 을 요청해도 XML 로 옴. 원인 예외는 응답 원문이 실려 이어 붙이지 않음
    @Suppress("SwallowedException")
    private fun parse(text: String): JsonNode =
        try {
            objectMapper.readTree(text)
        } catch (e: JsonProcessingException) {
            val reason = Regex("<returnReasonCode>(\\d+)</returnReasonCode>").find(text)?.groupValues?.get(1)
            throw unavailable("not JSON, returnReasonCode=$reason")
        }

    private fun rowOf(item: JsonNode): PensionWorkplaceRow {
        val missing = FIELDS.filterNot(item::has)
        if (missing.isNotEmpty()) throw unavailable("missing $missing")

        fun text(field: String) =
            item
                .path(field)
                .takeUnless { it.isNull }
                ?.asText()
                .orEmpty()
        return PensionWorkplaceRow(
            month = text("dataCrtYm"),
            name = text("wkplNm"),
            businessNo = text("bzowrRgstNo").take(BUSINESS_NO_LENGTH),
            address = text("wkplRoadNmDtlAddr"),
            joined = text("wkplJnngStcd") == JOINED,
        )
    }

    private fun unavailable(reason: String): BusinessException {
        log.error("[NPS_SEARCH_FAILED] reason={}", reason)
        return BusinessException(BusinessErrorCode.PENSION_SEARCH_UNAVAILABLE)
    }
}
