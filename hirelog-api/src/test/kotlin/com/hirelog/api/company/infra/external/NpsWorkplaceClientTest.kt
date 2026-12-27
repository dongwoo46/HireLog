package com.hirelog.api.company.infra.external

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.common.exception.BusinessException
import com.hirelog.api.company.application.port.PensionWorkplaceRow
import com.hirelog.api.company.infra.external.nps.NpsWorkplaceClient
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.ClientResponse
import org.springframework.web.reactive.function.client.ExchangeFunction
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono

@DisplayName("국민연금 가입 사업장 조회 테스트")
class NpsWorkplaceClientTest {
    private val asked = mutableListOf<String>()

    private fun client(
        vararg bodies: String,
        key: String = "a+b/c=",
        status: HttpStatus = HttpStatus.OK,
    ): NpsWorkplaceClient {
        val exchange =
            ExchangeFunction { request ->
                asked += request.url().rawQuery
                Mono.just(
                    ClientResponse
                        .create(status)
                        .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                        .body(bodies[(asked.size - 1).coerceAtMost(bodies.size - 1)])
                        .build(),
                )
            }
        val webClient =
            WebClient
                .builder()
                .baseUrl("https://apis.data.go.kr")
                .exchangeFunction(exchange)
                .build()
        return NpsWorkplaceClient(webClient, jacksonObjectMapper(), key)
    }

    private fun body(
        total: Int,
        items: String,
    ) = """{"response":{"header":{"resultCode":"00"},"body":{"items":$items,"totalCount":$total}}}"""

    private val item =
        """{"dataCrtYm":"202611","wkplNm":"(주)가나","bzowrRgstNo":"111111****",""" +
            """"wkplRoadNmDtlAddr":"서울특별시 관악구 관악로","wkplJnngStcd":"1","seq":1}"""

    @Test
    @DisplayName("키의 + 와 = 를 한 번만 인코딩해 보내고 사업자번호는 앞 6자리만 쓴다")
    fun readsRows() {
        val rows = client(body(1, """{"item":$item}""")).find("가 나")

        assertThat(rows).containsExactly(
            PensionWorkplaceRow("202611", "(주)가나", "111111", "서울특별시 관악구 관악로", true),
        )
        assertThat(asked.single())
            .contains("serviceKey=a%2Bb%2Fc%3D", "wkplNm=%EA%B0%80%20%EB%82%98", "numOfRows=100", "pageNo=1")
    }

    @Test
    @DisplayName("여러 쪽을 이어 읽고, 500건을 넘으면 읽지 않았다고 알린다")
    fun readsPages() {
        val page = body(150, """{"item":[${List(100) { item }.joinToString()}]}""")
        val rest = body(150, """{"item":[${List(50) { item }.joinToString()}]}""")

        assertThat(client(page, rest).find("가나")).hasSize(150)
        assertThat(client(body(501, """{"item":$item}""")).find("가나")).isNull()
    }

    @Test
    @DisplayName("결과가 없으면 items 가 빈 문자열로 온다")
    fun readsEmpty() {
        assertThat(client(body(0, "\"\"")).find("가나")).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "<OpenAPI_ServiceResponse><cmmMsgHeader><returnReasonCode>30</returnReasonCode></cmmMsgHeader></OpenAPI_ServiceResponse>",
            """{"response":{"header":{"resultCode":"22"}}}""",
            """{"response":{"header":{"resultCode":"00"},"body":{}}}""",
            """{"response":{"header":{"resultCode":"00"},"body":{"items":{"item":{"wkplNm":"가나"}},"totalCount":1}}}""",
            """{"response":{"header":{"resultCode":"00"},"body":{"items":"","totalCount":3}}}""",
        ],
    )
    @DisplayName("키 오류, 한도 초과, 빠진 항목, 덜 온 줄은 실패로 알린다")
    fun failsLoudly(response: String) {
        assertThatThrownBy { client(response).find("가나") }.isInstanceOf(BusinessException::class.java)
    }

    @Test
    @DisplayName("HTTP 오류와 빈 키도 실패이고 예외에 키가 남지 않는다")
    fun hidesKey() {
        assertThatThrownBy { client("x", status = HttpStatus.INTERNAL_SERVER_ERROR).find("가나") }
            .isInstanceOf(BusinessException::class.java)
            .hasNoCause()
            .hasMessageNotContaining("a+b")
        asked.clear()
        assertThatThrownBy { client("x", key = " ").find("가나") }.isInstanceOf(BusinessException::class.java)
        assertThat(asked).isEmpty()
    }
}
