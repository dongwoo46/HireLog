package com.hirelog.api.relation.application.jobpreference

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
}
