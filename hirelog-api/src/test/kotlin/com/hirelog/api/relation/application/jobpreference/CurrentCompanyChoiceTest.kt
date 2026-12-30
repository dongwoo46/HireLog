package com.hirelog.api.relation.application.jobpreference

import com.hirelog.api.company.domain.ChosenWorkplace
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("지금 회사 고르기와 등록 값 테스트")
class CurrentCompanyChoiceTest {
    @ParameterizedTest
    @ValueSource(
        strings = [
            "https://www.wanted.co.kr/company/12345",
            "http://wanted.co.kr/company/12345/",
            "www.wanted.co.kr/company/12345?utm=a#top",
            " 12345 ",
        ],
    )
    @DisplayName("원티드 회사 주소나 번호에서 번호만 꺼낸다")
    fun readsNumber(address: String) {
        assertThat(CurrentCompanyChoice.of(null, address, null).externalId).isEqualTo("12345")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "https://www.wanted.co.kr/wd/12345",
            "https://www.wanted.co.kr/company/7e5c7b3b846821",
            "https://evil.example/www.wanted.co.kr/company/12345",
            "https://www.wanted.co.kr.evil.example/company/12345",
            "https://www.wanted.co.kr/company/",
            "0",
            "123456789012345678901",
            "예시회사",
            "",
        ],
    )
    @DisplayName("원티드 회사 번호가 없는 값은 거절한다")
    fun rejectsOthers(address: String) {
        assertThatThrownBy { CurrentCompanyChoice.of(null, address, null) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    @DisplayName("모은 회사와 새 등록 중 하나만 받고, 빈 옛 이름은 없는 것으로 본다")
    fun takesExactlyOne() {
        assertThatThrownBy { CurrentCompanyChoice.of(1, "12345", null) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { CurrentCompanyChoice.of(null, null, null) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { CurrentCompanyChoice.of(1, null, "가".repeat(101)) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThat(CurrentCompanyChoice.of(1, null, "  ").formerName).isNull()
        assertThat(CurrentCompanyChoice.of(1, null, " 옛회사 ").formerName).isEqualTo("옛회사")
    }

    private val workplace = ChosenWorkplace("(주)가나", "111111", "서울특별시 관악구 관악로")

    @Test
    @DisplayName("국민연금 사업장은 이름과 주소로 번호를 만들어, 같은 사업장이면 같고 지점이면 다르다")
    fun keysWorkplace() {
        val key = CurrentCompanyChoice.of(null, null, null, workplace).externalId

        assertThat(key).matches("111111-[0-9a-f]{16}")
        assertThat(CurrentCompanyChoice.of(null, null, null, workplace.copy()).externalId).isEqualTo(key)
        assertThat(CurrentCompanyChoice.of(null, null, null, workplace.copy(address = "부산광역시 중구")).externalId)
            .isNotEqualTo(key)
    }

    @Test
    @DisplayName("이름이 없거나 번호가 6자리가 아닌 사업장, 다른 값과 함께 온 사업장은 거절한다")
    fun rejectsWorkplace() {
        val broken =
            listOf(
                workplace.copy(name = " "),
                workplace.copy(name = "가".repeat(201)),
                workplace.copy(businessNo = "11111"),
                workplace.copy(businessNo = "11111a"),
                workplace.copy(address = "가".repeat(301)),
            )
        broken.forEach {
            assertThatThrownBy { CurrentCompanyChoice.of(null, null, null, it) }.isInstanceOf(IllegalArgumentException::class.java)
        }
        assertThatThrownBy { CurrentCompanyChoice.of(1, null, null, workplace) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
