package com.hirelog.api.company.presentation.controller

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.company.application.CompanyListFilter
import com.hirelog.api.company.application.CompanyMetricCondition
import com.hirelog.api.company.application.CompanyProfileReadService
import com.hirelog.api.company.application.EmployeeRange
import com.hirelog.api.company.application.SalesRange
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders

@DisplayName("회사 목록 API 의 조건 읽기 테스트")
class CompanyProfileControllerTest {
    private val service = mockk<CompanyProfileReadService>()
    private val mvc = MockMvcBuilders.standaloneSetup(CompanyProfileController(service, mockk())).build()

    private fun expectFilter(filter: CompanyListFilter) = verify { service.findPage(null, 0, 20, filter) }

    private fun list(vararg params: Pair<String, String>) {
        every { service.findPage(any(), any(), any(), any()) } returns PagedResult.of(emptyList(), 0, 20, 0)
        mvc
            .get("/api/company-profiles") { params.forEach { param(it.first, it.second) } }
            .andExpect { status { isOk() } }
    }

    @Test
    @DisplayName("조건이 없으면 거르지 않는다")
    fun readsNoFilter() {
        list()

        expectFilter(CompanyListFilter())
    }

    @Test
    @DisplayName("구간은 쉼표로 여러 개를 받고 업종 이름의 쉼표는 나누지 않는다")
    fun readsFilter() {
        list(
            "employees" to "FROM_50,FROM_300",
            "sales" to "FROM_10B",
            "minSalary" to "50000000",
            "industry" to "IT, 컨텐츠",
        )

        val metrics =
            CompanyMetricCondition(
                setOf(EmployeeRange.FROM_50, EmployeeRange.FROM_300),
                setOf(SalesRange.FROM_10B),
                50_000_000,
            )
        expectFilter(CompanyListFilter(metrics, "IT, 컨텐츠"))
    }

    @Test
    @DisplayName("모르는 구간은 400 이고 업종 선택지는 번호 주소와 겹치지 않는다")
    fun rejectsUnknownRange() {
        every { service.findIndustries() } returns listOf("IT")

        mvc.get("/api/company-profiles?employees=HUGE").andExpect { status { isBadRequest() } }
        mvc.get("/api/company-profiles/industries").andExpect { status { isOk() } }
        verify { service.findIndustries() }
    }
}
