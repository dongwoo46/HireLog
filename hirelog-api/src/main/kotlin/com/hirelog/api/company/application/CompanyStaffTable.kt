package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.JsonNode
import com.hirelog.api.company.application.view.CompanyStaffView

/** 합계 행에 적는 이름. 앞의 이름이 있으면 뒤의 이름은 부문으로 봄 */
private val TOTAL_NAMES = listOf(setOf("합계", "총합계", "총계", "소계", "성별합계"), setOf("전체", "전사"))

/** 천원이나 백만원으로 적은 급여를 원으로 읽지 않기 위한 범위 */
private const val MIN_SALARY = 10_000_000L
private const val MAX_SALARY = 1_000_000_000L

private class StaffRow(
    row: JsonNode,
) {
    val part = row.path("fo_bbm").asText().filterNot(Char::isWhitespace)
    private val writtenCount = row.path("sm")
    val count = writtenCount.amountOrNull() ?: 0
    val isUnreadable = writtenCount.textOrNull().let { it != null && it != BLANK } && writtenCount.amountOrNull() == null
    val salary = row.path("jan_salary_am").amountOrNull()?.takeIf { it in MIN_SALARY..MAX_SALARY }
}

/** 사업보고서의 직원 표. 결산월을 바꾼 해는 한 표에 결산일이 둘 */
internal fun readStaff(rows: List<JsonNode>): List<CompanyStaffView> =
    rows.groupBy { it.path("stlm_dt").textOrNull() }.mapNotNull { (settledOn, table) -> settledOn?.let { staffOf(it, table) } }

/** 부문과 성별마다 한 줄이라 회사 전체로 합침 */
private fun staffOf(
    settledOn: String,
    rows: List<JsonNode>,
): CompanyStaffView? {
    val baseDate = dateOrNull(settledOn.replace("-", ""))
    val staffRows = rows.map(::StaffRow)
    val counted = if (staffRows.any { it.isUnreadable }) emptyList() else countedOnce(staffRows.filter { it.count > 0 })
    if (baseDate == null || counted.isEmpty()) return null
    return CompanyStaffView(baseDate, counted.sumOf { it.count }, averageSalary(counted))
}

/** 합계 행이 섞여 있으면 합계만. 나머지의 합과 다르면 무엇의 합계인지 몰라 쓰지 않음 */
private fun countedOnce(rows: List<StaffRow>): List<StaffRow> {
    for (names in TOTAL_NAMES) {
        val (totals, parts) = rows.partition { it.part in names }
        if (totals.isNotEmpty() && parts.isNotEmpty()) {
            return if (totals.sumOf { it.count } == parts.sumOf { it.count }) totals else emptyList()
        }
    }
    return rows
}

/** 1인 평균을 인원으로 가중. 급여 총액 칸은 자릿수가 틀린 보고서가 있어 쓰지 않음 */
private fun averageSalary(rows: List<StaffRow>): Long? {
    val salaries = rows.mapNotNull { row -> row.salary?.let { it to row.count } }
    if (salaries.size < rows.size) return null
    val weighted = salaries.sumOf { (salary, count) -> salary.toBigDecimal() * count.toBigDecimal() }
    return weighted
        .divideToIntegralValue(rows.sumOf { it.count }.toBigDecimal())
        .toLong()
}
