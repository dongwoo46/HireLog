package com.hirelog.api.recommend.application.profile

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.exc.ValueInstantiationException
import com.hirelog.api.common.logging.log
import com.hirelog.api.recommend.domain.CareerProfile
import org.springframework.stereotype.Component

/** 올린 파일에서 정해 둔 칸만 읽음. 모르는 칸이 하나라도 있으면 거절 */
@Component
class CareerProfileParser(
    objectMapper: ObjectMapper,
) {
    private val reader = objectMapper.readerFor(CareerProfile::class.java).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)

    fun parse(body: JsonNode): CareerProfile =
        try {
            reader.readValue(body)
        } catch (e: ValueInstantiationException) {
            reject(e, (e.cause as? IllegalArgumentException)?.message)
        } catch (e: JsonProcessingException) {
            reject(e, null)
        }

    // Jackson 메시지에는 올린 값이 실려 원인으로 붙이지 않음
    private fun reject(
        cause: JsonProcessingException,
        reason: String?,
    ): Nothing {
        log.warn("[CAREER_PROFILE_REJECTED] type={}", cause.javaClass.simpleName)
        throw IllegalArgumentException(reason ?: "프로필 파일의 형식이 맞지 않아요. 정해 둔 칸만 넣을 수 있어요.")
    }
}
