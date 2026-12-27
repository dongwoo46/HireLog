package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.view.CompanyVentureCertificateView
import com.hirelog.api.company.application.view.CompanyVentureView
import org.springframework.stereotype.Component
import java.time.LocalDate

/** 벤처기업명단에서 찾은 줄을 화면에 보여줄 값으로 옮김. 항목 이름은 명단의 열 이름 */
@Component
class CompanyVentureReader(
    private val objectMapper: ObjectMapper,
) {
    fun read(company: CompanyRecord): CompanyVentureView? {
        val payload = objectMapper.readPayload(company, CompanyDataSource.VENTURE) ?: return null
        // 수집기가 새로 찾은 확인서를 앞에 둠
        val rows = payload.json.path("certificates").toList()
        val latest = rows.firstOrNull()
        return CompanyVentureView(
            companyName = latest?.path("업체명")?.textOrNull(),
            address = latest?.path("주소")?.textOrNull(),
            evidence = payload.json.path("evidence").mapNotNull { it.textOrNull() },
            certificates = rows.map(::certificateOf).sortedByDescending { it.startsOn },
            listedOn = dayOrNull(payload.json.path("listed_on")),
            collectedAt = payload.collectedAt,
        )
    }

    private fun certificateOf(row: JsonNode) =
        CompanyVentureCertificateView(
            type = row.path("벤처확인유형").textOrNull(),
            startsOn = dayOrNull(row.path("벤처유효시작일")),
            endsOn = dayOrNull(row.path("벤처유효종료일")),
            industry = row.path("업종명(11차)").textOrNull(),
            product = row.path("주생산품").textOrNull(),
        )

    /** 예: 2026-05-21 */
    private fun dayOrNull(value: JsonNode): LocalDate? = value.textOrNull()?.let { dateOrNull(it.replace("-", "")) }
}
