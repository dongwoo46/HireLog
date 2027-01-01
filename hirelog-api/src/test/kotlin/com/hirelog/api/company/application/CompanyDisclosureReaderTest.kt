package com.hirelog.api.company.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.company.application.port.CompanyRecord
import com.hirelog.api.company.application.port.CompanySourceRecord
import com.hirelog.api.company.application.view.CompanyFinanceView
import com.hirelog.api.company.application.view.CompanyStaffView
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("전자공시 원본 읽기 테스트")
class CompanyDisclosureReaderTest {
    private val reader = CompanyDisclosureReader(jacksonObjectMapper())

    private fun account(
        name: String,
        amounts: List<String>,
        kind: String = "CFS",
        currency: String = "KRW",
        year: Int = 2025,
    ): String {
        val terms =
            listOf("thstrm", "frmtrm", "bfefrmtrm").zip(amounts).withIndex().joinToString { (index, term) ->
                val at = year - index
                """"${term.first}_dt": "$at.01.01 ~ $at.12.31", "${term.first}_amount": "${term.second}""""
            }
        return """{"fs_div": "$kind", "sj_div": "IS", "account_nm": "$name", "currency": "$currency", $terms}"""
    }

    private fun staff(
        part: String,
        gender: String,
        count: String,
        salary: String,
    ) = """{"fo_bbm": "$part", "sexdstn": "$gender", "sm": "$count", "jan_salary_am": "$salary", "stlm_dt": "2025-12-31"}"""

    private fun report(
        finances: List<String> = emptyList(),
        employees: List<String> = emptyList(),
    ) = """{"finances": $finances, "employees": $employees}"""

    private fun read(vararg reports: Pair<String, String>) =
        reader.read(
            CompanyRecord(
                1,
                "가나",
                listOf(
                    CompanySourceRecord(
                        "DART",
                        "FETCHED",
                        """{"company": {"corp_name": "(주)가나", "corp_cls": "K", "stock_code": "170790"},
                            "reports": {${reports.joinToString { "\"${it.first}\": ${it.second}" }}}}""",
                        null,
                        LocalDateTime.of(2026, 12, 27, 1, 0),
                    ),
                ),
                "WANTED",
            ),
        )!!

    private fun staffOf(vararg rows: String) = read("2025" to report(employees = rows.toList())).staff

    @Test
    @DisplayName("한 보고서의 3년치를 해마다 나누고 연결을 먼저 보여준다")
    fun splitsThreeYears() {
        val found =
            read(
                "2025" to
                    report(
                        listOf(
                            account("매출액", listOf("9", "9", "9")).replace("\"IS\"", "\"BS\""),
                            account("매출액", listOf("1,300", "1,200", "1,100")),
                            account("영업이익(손실)", listOf("30", "-20", "-")),
                            account("당기순이익(손실)", listOf("3", "2", "1")),
                            account("당기순이익(손실)", listOf("3", "2", "1")),
                            account("매출액", listOf("500"), kind = "OFS"),
                            account("매출액", listOf("7"), kind = "OFS", currency = "USD"),
                        ),
                    ),
            )

        assertThat(found.market).isEqualTo("코스닥")
        assertThat(found.stockCode).isEqualTo("170790")
        assertThat(found.collectedAt).isEqualTo(LocalDate.of(2026, 12, 27))
        assertThat(found.finances).containsExactly(
            CompanyFinanceView(LocalDate.of(2025, 12, 31), true, 1300, 30, 3),
            CompanyFinanceView(LocalDate.of(2025, 12, 31), false, 500, null, null),
            CompanyFinanceView(LocalDate.of(2024, 12, 31), true, 1200, -20, 2),
            CompanyFinanceView(LocalDate.of(2023, 12, 31), true, 1100, null, 1),
        )
    }

    @Test
    @DisplayName("같은 해가 두 보고서에 있으면 나중 보고서의 값을 쓴다")
    fun prefersLaterReport() {
        val found =
            read(
                "2024" to report(listOf(account("매출액", listOf("1", "5"), year = 2024))),
                "2025" to report(listOf(account("매출액", listOf("3", "2")))),
            )

        assertThat(found.finances.map { it.baseDate.year to it.sales }).containsExactly(2025 to 3L, 2024 to 2L, 2023 to 5L)
    }

    @Test
    @DisplayName("평균 급여는 부문과 성별의 1인 평균을 인원으로 가중한다")
    fun weightsSalaryByHeadcount() {
        assertThat(
            staffOf(
                staff("연구", "남", "3", "60,000,000"),
                staff("연구", "여", "1", "40,000,000"),
                staff("생산", "여", "-", "-"),
                staff("생산", "남", "0", "0"),
            ),
        ).containsExactly(CompanyStaffView(LocalDate.of(2025, 12, 31), 4, 55_000_000))
    }

    @Test
    @DisplayName("합계 행은 나머지의 합과 맞을 때만 쓰고 두 번 세지 않는다")
    fun usesTotalRowsOnce() {
        val parts = arrayOf(staff("물류", "남", "2", "-"), staff("해운", "남", "1", "-"))

        assertThat(staffOf(*parts, staff("성별합계", "남", "3", "70,000,000")))
            .containsExactly(CompanyStaffView(LocalDate.of(2025, 12, 31), 3, 70_000_000))
        assertThat(staffOf(*parts, staff("합 계", "남", "2", "70,000,000"))).isEmpty()
        // «전사» 가 부문 자리에 있고 합계가 따로 있는 표
        assertThat(staffOf(staff("전사", "남", "3", "70,000,000"), staff("성별합계", "남", "3", "70,000,000")).single().employees)
            .isEqualTo(3)
        // 부문 없이 합계만 두 종류인 표
        listOf("합계" to "성별합계", "소계" to "총계", "전사" to "전체").forEach { (first, second) ->
            assertThat(staffOf(staff(first, "남", "3", "-"), staff(second, "남", "3", "70,000,000")))
                .containsExactly(CompanyStaffView(LocalDate.of(2025, 12, 31), 3, 70_000_000))
            assertThat(staffOf(staff(first, "남", "3", "-"), staff(second, "남", "4", "70,000,000"))).isEmpty()
        }
        // 부문을 나누지 않은 회사
        assertThat(staffOf(staff("전사", "남", "3", "70,000,000")).single().employees).isEqualTo(3)
    }

    @Test
    @DisplayName("한 해에 결산이 둘이면 결산일마다 나눈다")
    fun splitsTwoSettlements() {
        val june = staff("가", "남", "3", "70,000,000").replace("2025-12-31", "2025-06-30")
        val juneSales = account("매출액", listOf("5")).replace("2025.01.01 ~ 2025.12.31", "2025.01.01 ~ 2025.06.30")

        val found =
            read("2025" to report(listOf(juneSales, account("매출액", listOf("7"))), listOf(june, staff("가", "남", "4", "70,000,000"))))

        assertThat(found.staff.map { it.baseDate to it.employees })
            .containsExactly(LocalDate.of(2025, 12, 31) to 4L, LocalDate.of(2025, 6, 30) to 3L)
        assertThat(found.finances.map { it.baseDate to it.sales })
            .containsExactly(LocalDate.of(2025, 12, 31) to 7L, LocalDate.of(2025, 6, 30) to 5L)
    }

    @Test
    @DisplayName("급여가 일부 비었거나 단위가 다른 것으로 보이면 인원만 보여준다")
    fun hidesUnreliableSalary() {
        assertThat(staffOf(staff("가", "남", "3", "70,000,000"), staff("가", "여", "1", "-")).single())
            .isEqualTo(CompanyStaffView(LocalDate.of(2025, 12, 31), 4, null))
        assertThat(staffOf(staff("가", "남", "3", "70,000")).single().averageSalary).isNull()
        assertThat(staffOf(staff("가", "남", "3", "70,000,000"), staff("가", "여", "3", "50,000")).single().averageSalary).isNull()
        assertThat(staffOf(staff("-", "남", "-", "-"))).isEmpty()
        // 해를 다 채우지 못한 한 명 때문에 회사 평균을 비우지 않음. 대원화성의 실제 값
        assertThat(staffOf(staff("가", "남", "3", "70,000,000"), staff("가", "여", "1", "3,765,990")).single().averageSalary)
            .isEqualTo(53_441_497)
        // 결산일이 빈 줄을 빼고 나머지만 더하지 않음
        assertThat(staffOf(staff("가", "남", "3", "70,000,000"), staff("가", "여", "5", "70,000,000").replace("2025-12-31", "")))
            .isEmpty()
        // 읽지 못한 인원을 빼고 나머지만 더하지 않음
        assertThat(staffOf(staff("가", "남", "3", "70,000,000"), staff("가", "여", "약 5명", "70,000,000"))).isEmpty()
    }
}
