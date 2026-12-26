package com.hirelog.api.company.application

import com.fasterxml.jackson.databind.JsonNode
import com.hirelog.api.company.application.view.CompanyStaffView

/** 부문을 나눈 표에 함께 적는 합계 행의 이름. 부문을 나누지 않은 회사는 이 이름만 적음 */
private val TOTAL_NAMES = setOf("합계", "총합계", "총계", "소계", "성별합계", "전체", "전사")

/** 천원이나 백만원으로 적은 급여를 원으로 읽지 않기 위한 범위. 해를 다 채우지 못한 사람이 있어 한 줄의 아래쪽은 더 낮음 */
private const val MIN_ROW_SALARY = 1_000_000L
private const val MIN_SALARY = 10_000_000L
private const val MAX_SALARY = 1_000_000_000L

private class StaffRow(
    row: JsonNode,
) {
    val part = row.path("fo_bbm").asText().filterNot(Char::isWhitespace)
    private val writtenCount = row.path("sm")
    val count = writtenCount.amountOrNull() ?: 0
    val isUnreadable = writtenCount.textOrNull().let { it != null && it != BLANK } && writtenCount.amountOrNull() == null
    val salary = row.path("jan_salary_am").amountOrNull()?.takeIf { it in MIN_ROW_SALARY..MAX_SALARY }
}

/** 사업보고서의 직원 표. 결산월을 바꾼 해는 한 표에 결산일이 둘 */
internal fun readStaff(rows: List<JsonNode>): List<CompanyStaffView> {
    val tables = rows.groupBy { it.path("stlm_dt").textOrNull() }
    // 결산일이 빈 줄은 어느 해의 인원인지 몰라 나머지도 쓰지 않음
    if (null in tables) return emptyList()
    return tables.mapNotNull { (settledOn, table) -> staffOf(settledOn.orEmpty(), table) }
}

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

/** 합계 행이 섞여 있으면 같은 인원을 여러 번 적은 것. 묶음마다 인원이 같을 때만 한 묶음을 씀 */
private fun countedOnce(rows: List<StaffRow>): List<StaffRow> {
    val (totals, parts) = rows.partition { it.part in TOTAL_NAMES }
    val tables = totals.groupBy { it.part }.values + listOf(parts).filter { it.isNotEmpty() }
    if (tables.distinctBy { table -> table.sumOf { it.count } }.size > 1) return emptyList()
    return tables.find { table -> table.all { it.salary != null } } ?: tables.firstOrNull().orEmpty()
}

/** 1인 평균을 인원으로 가중. 급여 총액 칸은 자릿수가 틀린 보고서가 있어 쓰지 않음 */
private fun averageSalary(rows: List<StaffRow>): Long? {
    val salaries = rows.mapNotNull { row -> row.salary?.let { it to row.count } }
    if (salaries.size < rows.size) return null
    val weighted = salaries.sumOf { (salary, count) -> salary.toBigDecimal() * count.toBigDecimal() }
    return weighted
        .divideToIntegralValue(rows.sumOf { it.count }.toBigDecimal())
        .toLong()
        .takeIf { it >= MIN_SALARY }
}
