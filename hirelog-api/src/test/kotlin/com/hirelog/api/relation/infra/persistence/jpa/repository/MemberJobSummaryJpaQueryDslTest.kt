package com.hirelog.api.relation.infra.persistence.jpa.repository

import com.querydsl.jpa.impl.JPAQueryFactory
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("MemberJobSummaryJpaQueryDsl 테스트")
class MemberJobSummaryJpaQueryDslTest {

    private val repository = MemberJobSummaryJpaQueryDsl(mockk<JPAQueryFactory>())

    @ParameterizedTest
    @CsvSource("0,101", "0,0", "-1,20")
    @DisplayName("범위를 벗어난 page 와 size 는 조회하지 않고 거부한다")
    fun rejectsOutOfRange(page: Int, size: Int) {
        assertThatThrownBy { repository.findMySummaries(1L, null, null, null, null, page, size) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }
}
