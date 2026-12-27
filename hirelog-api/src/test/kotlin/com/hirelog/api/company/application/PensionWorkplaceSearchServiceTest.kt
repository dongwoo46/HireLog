package com.hirelog.api.company.application

import com.hirelog.api.common.exception.BusinessErrorCode
import com.hirelog.api.common.exception.BusinessException
import com.hirelog.api.company.application.port.PensionWorkplaceClient
import com.hirelog.api.company.application.port.PensionWorkplaceRow
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.YearMonth

@DisplayName("국민연금 사업장 검색 테스트")
class PensionWorkplaceSearchServiceTest {
    private val client = mockk<PensionWorkplaceClient>()
    private val quota = mockk<PensionSearchQuota>(relaxed = true)
    private val service = PensionWorkplaceSearchService(client, quota)

    private fun month(back: Long = 1) =
        YearMonth
            .now()
            .minusMonths(back)
            .toString()
            .replace("-", "")

    private fun row(
        month: String = month(),
        name: String = "(주)가나",
        businessNo: String = "111111",
        address: String = "서울특별시 관악구 관악로",
        joined: Boolean = true,
    ) = PensionWorkplaceRow(month, name, businessNo, address, joined)

    private fun found(vararg rows: PensionWorkplaceRow): List<String> {
        every { client.find("가나") } returns rows.toList()
        return service.search(7, "가나").workplaces.map { "${it.name}|${it.businessNo}|${it.address}" }
    }

    @Test
    @DisplayName("달마다의 줄을 사업장 하나로 묶고 가장 최근 달의 주소를 보인다")
    fun groupsMonths() {
        assertThat(found(row(month(2), address = "부산광역시 중구 중앙로"), row(month(1))))
            .containsExactly("(주)가나|111111|서울특별시 관악구 관악로")
    }

    @Test
    @DisplayName("같은 달에 주소가 여럿이면 주소마다 보인다")
    fun keepsBranches() {
        assertThat(found(row(address = "부산광역시 중구 중앙로"), row(), row())).hasSize(2)
    }

    @Test
    @DisplayName("탈퇴했거나 석 달 넘게 안 보이거나 사업자번호가 없는 곳은 뺀다")
    fun dropsInactive() {
        assertThat(
            found(
                row(month(2)),
                row(month(1), joined = false),
                row(month(5), businessNo = "222222"),
                row(businessNo = ""),
                row(businessNo = "333333"),
            ),
        ).containsExactly("(주)가나|333333|서울특별시 관악구 관악로")
    }

    @Test
    @DisplayName("이름이 흔해 다 읽지 못하면 일부만 보이지 않는다")
    fun reportsTooMany() {
        every { client.find("가나") } returns null

        val result = service.search(7, " 가나 ")

        assertThat(result.tooMany).isTrue()
        assertThat(result.workplaces).isEmpty()
    }

    @Test
    @DisplayName("두 글자보다 짧거나 너무 긴 이름은 부르지 않는다")
    fun rejectsShortName() {
        listOf(" 가 ", "가".repeat(101)).forEach {
            assertThatThrownBy { service.search(7, it) }.isInstanceOf(IllegalArgumentException::class.java)
        }
        verify(exactly = 0) { client.find(any()) }
    }

    @Test
    @DisplayName("검색할 때마다 회원의 하루 횟수를 쓰고, 다 쓰면 부르지 않는다")
    fun usesQuota() {
        every { client.find("가나") } returns emptyList()
        service.search(7, "가나")
        every { quota.take(7) } throws BusinessException(BusinessErrorCode.PENSION_SEARCH_LIMIT_EXCEEDED)

        assertThatThrownBy { service.search(7, "가나") }.isInstanceOf(BusinessException::class.java)
        verify(exactly = 1) { client.find("가나") }
    }
}
