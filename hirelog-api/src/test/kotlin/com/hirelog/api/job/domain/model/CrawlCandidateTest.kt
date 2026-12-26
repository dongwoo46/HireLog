package com.hirelog.api.job.domain.model

import com.hirelog.api.job.domain.type.CrawlCandidateStatus
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("CrawlCandidate 테스트")
class CrawlCandidateTest {

    private fun candidate() = CrawlCandidate.create(
        url = "https://www.wanted.co.kr/wd/1",
        platform = "WANTED",
        brandName = "회사",
        positionName = "백엔드"
    )

    @Test
    @DisplayName("생성 직후 PENDING, 시도 0회")
    fun create() {
        val c = candidate()

        assertThat(c.status).isEqualTo(CrawlCandidateStatus.PENDING)
        assertThat(c.attemptCount).isZero()
    }

    @Test
    @DisplayName("빈 url 은 생성할 수 없다")
    fun createBlankUrl() {
        assertThatThrownBy {
            CrawlCandidate.create(" ", "WANTED", "회사", "백엔드")
        }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    @DisplayName("투입 완료 후에는 다시 투입할 수 없다")
    fun submittedIsTerminal() {
        val c = candidate()
        c.markSubmitted()

        assertThat(c.status).isEqualTo(CrawlCandidateStatus.SUBMITTED)
        assertThatThrownBy { c.markSubmitted() }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { c.recordFailure("x") }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    @DisplayName("실패는 상한 전까지 PENDING 유지, 상한 도달 시 FAILED")
    fun failureReachesLimit() {
        val c = candidate()

        repeat(CrawlCandidate.MAX_ATTEMPTS - 1) { c.recordFailure("err") }
        assertThat(c.status).isEqualTo(CrawlCandidateStatus.PENDING)

        c.recordFailure("err")
        assertThat(c.status).isEqualTo(CrawlCandidateStatus.FAILED)
        assertThat(c.attemptCount).isEqualTo(CrawlCandidate.MAX_ATTEMPTS)
    }

    @Test
    @DisplayName("오류 메시지는 500자로 잘린다")
    fun errorMessageTruncated() {
        val c = candidate()
        c.recordFailure("a".repeat(900))

        assertThat(c.lastError).hasSize(500)
    }
}
