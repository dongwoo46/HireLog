package com.hirelog.api.job.presentation.controller

import com.hirelog.api.job.presentation.controller.dto.request.JobSummaryTextReq
import com.hirelog.api.job.presentation.controller.dto.request.JobSummaryUrlReq
import jakarta.validation.Validation
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("공고 등록 요청 검증 테스트")
class JobSummaryRegisterReqTest {

    private val validator = Validation.buildDefaultValidatorFactory().validator

    private fun invalidFields(request: Any): List<String> =
        validator.validate(request).map { it.propertyPath.toString() }

    @Test
    @DisplayName("본문은 50,000자까지만 받는다")
    fun limitsText() {
        assertThat(invalidFields(JobSummaryTextReq("회사", "직무", "a".repeat(50_000)))).isEmpty()
        assertThat(invalidFields(JobSummaryTextReq("회사", "직무", "a".repeat(50_001)))).containsExactly("jdText")
    }

    @Test
    @DisplayName("회사명은 저장 칸 길이인 100자까지만 받는다")
    fun limitsBrandName() {
        val longest = "가".repeat(100)

        assertThat(invalidFields(JobSummaryTextReq(longest, "직무", "본문"))).isEmpty()
        assertThat(invalidFields(JobSummaryTextReq(longest + "가", "직무", "본문"))).containsExactly("brandName")
        assertThat(invalidFields(JobSummaryUrlReq(longest + "가", "직무", "https://localhost/")))
            .containsExactly("brandName")
    }

    @Test
    @DisplayName("주소는 저장 칸 길이인 1000자까지만 받는다")
    fun limitsUrl() {
        val prefix = "https://localhost/"

        assertThat(invalidFields(JobSummaryUrlReq("회사", "직무", prefix.padEnd(1000, 'a')))).isEmpty()
        assertThat(invalidFields(JobSummaryUrlReq("회사", "직무", prefix.padEnd(1001, 'a')))).containsExactly("url")
    }
}
