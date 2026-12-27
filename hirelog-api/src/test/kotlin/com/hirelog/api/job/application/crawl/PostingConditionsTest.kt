package com.hirelog.api.job.application.crawl

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.job.domain.model.PostingConditions
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("공고 조건 변환 테스트")
class PostingConditionsTest {
    private val mapper = WantedPostingMapper(jacksonObjectMapper())

    private fun conditionsOf(payload: Map<String, Any?>): PostingConditions =
        mapper.map(mapOf("payload" to payload + ("id" to 1)), "https://www.wanted.co.kr/wd/1", "예시회사", "백엔드").conditions

    @ParameterizedTest
    @CsvSource(
        nullValues = ["-"],
        value = [
            "true,false,0,0,0~0",
            "true,true,0,5,0~5",
            "false,true,3,100,3~null",
            "false,true,3,7,3~7",
            "false,true,7,3,7~null",
            "false,true,-,7,null~null",
            "false,false,3,7,null~null",
        ],
    )
    @DisplayName("상한 없음과 모르는 연차를 나눈다")
    fun readsYears(
        newbie: Boolean,
        expert: Boolean,
        from: Int?,
        to: Int?,
        expected: String,
    ) {
        val career = mapOf("is_newbie" to newbie, "is_expert" to expert, "annual_from" to from, "annual_to" to to)
        val conditions = conditionsOf(mapOf("career" to career))
        assertThat("${conditions.minYears}~${conditions.maxYears}").isEqualTo(expected)
    }

    @Test
    @DisplayName("지역과 원격은 원본에 있을 때만 채운다")
    fun readsLocation() {
        assertThat(conditionsOf(emptyMap())).isEqualTo(PostingConditions())
        val conditions = conditionsOf(mapOf("address" to mapOf("location" to "서울", "district" to " "), "is_remote_work" to false))
        assertThat(conditions.location).isEqualTo("서울")
        assertThat(conditions.isRemote).isFalse()
    }
}
