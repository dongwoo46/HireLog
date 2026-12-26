package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.JsonNode
import com.hirelog.api.company.application.view.CompanyStaffView

/** 부문을 나눈 표에 함께 적는 합계 행의 이름 */
private val TOTAL_NAMES = setOf("합계", "총합계", "총계", "소계", "성별합계", "전체", "전사")

/** 천원이나 백만원으로 적은 급여를 원으로 읽지 않기 위한 범위 */
private const val MIN_SALARY = 10_000_000L
private const val MAX_SALARY = 1_000_000_000L

private class StaffRow(
    row: JsonNode,
) {
    val isTotal = row.path("fo_bbm").asText().filterNot(Char::isWhitespace) in TOTAL_NAMES
    val count = row.path("sm").amountOrNull() ?: 0
    val salary = row.path("jan_salary_am").amountOrNull()?.takeIf { it > 0 }
}

/** 사업보고서의 직원 표. 부문과 성별마다 한 줄이라 회사 전체로 합침 */
internal fun readStaff(rows: List<JsonNode>): CompanyStaffView? {
    val baseDate = rows.firstNotNullOfOrNull { it.path("stlm_dt").textOrNull() }?.let { dateOrNull(it.replace("-", "")) }
    val counted = countedOnce(rows.map(::StaffRow).filter { it.count > 0 })
    if (baseDate == null || counted.isEmpty()) return null
    return CompanyStaffView(baseDate, counted.sumOf { it.count }, averageSalary(counted))
}

/** 합계 행이 섞여 있으면 합계만. 나머지의 합과 다르면 무엇의 합계인지 몰라 쓰지 않음 */
private fun countedOnce(rows: List<StaffRow>): List<StaffRow> {
    val (totals, parts) = rows.partition { it.isTotal }
    return when {
        totals.isEmpty() || parts.isEmpty() -> rows
        totals.sumOf { it.count } == parts.sumOf { it.count } -> totals
        else -> emptyList()
    }
}

/** 1인 평균을 인원으로 가중. 급여 총액 칸은 자릿수가 틀린 보고서가 있어 쓰지 않음 */
private fun averageSalary(rows: List<StaffRow>): Long? {
    val salaries = rows.mapNotNull { row -> row.salary?.let { it to row.count } }
    if (salaries.size < rows.size) return null
    val weighted = salaries.sumOf { (salary, count) -> salary.toBigDecimal() * count.toBigDecimal() }
    return weighted
        .divideToIntegralValue(rows.sumOf { it.count }.toBigDecimal())
        .toLong()
        .takeIf { it in MIN_SALARY..MAX_SALARY }
}
