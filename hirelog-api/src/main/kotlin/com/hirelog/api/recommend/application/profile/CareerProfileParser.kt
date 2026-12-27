package com.hirelog.api.recommend.application.profile

import com.fasterxml.jackson.annotation.JsonFormat
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.cfg.CoercionAction
import com.fasterxml.jackson.databind.cfg.CoercionInputShape
import com.fasterxml.jackson.databind.exc.ValueInstantiationException
import com.fasterxml.jackson.databind.type.LogicalType
import com.hirelog.api.common.logging.log
import com.hirelog.api.recommend.domain.CareerProfile
import org.springframework.stereotype.Component
import java.io.IOException
import java.time.LocalDate

/** 올린 파일에서 정해 둔 칸만 읽음. 모르는 칸이 하나라도 있으면 거절 */
@Component
class CareerProfileParser(
    objectMapper: ObjectMapper,
) {
    private val reader =
        objectMapper
            .copy()
            .apply {
                // 수집기처럼 글자를 숫자로, 숫자나 시각을 날짜로 바꿔 받지 않음
                listOf(LogicalType.Integer, LogicalType.Float).forEach { type ->
                    coercionConfigFor(type)
                        .setCoercion(CoercionInputShape.String, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.EmptyString, CoercionAction.Fail)
                }
                configOverride(LocalDate::class.java).format = JsonFormat.Value.forLeniency(false)
            }.readerFor(CareerProfile::class.java)
            .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .with(
                DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                // 꺼져 있으면 빠진 점수가 0 으로 채워짐
                DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,
                DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
            )

    fun parse(file: ByteArray): CareerProfile =
        try {
            // 본문이 null 이면 null 을 돌려줌
            reader.readValue<CareerProfile?>(file) ?: reject("EMPTY", null)
        } catch (e: ValueInstantiationException) {
            reject(e.javaClass.simpleName, (e.cause as? IllegalArgumentException)?.message)
        } catch (e: IOException) {
            reject(e.javaClass.simpleName, null)
        }

    // Jackson 메시지에는 올린 값이 실려 종류만 남기고 원인으로도 붙이지 않음
    private fun reject(
        type: String,
        reason: String?,
    ): Nothing {
        log.warn("[CAREER_PROFILE_REJECTED] type={}", type)
        throw IllegalArgumentException(reason ?: "프로필 파일의 형식이 맞지 않아요. 정해 둔 칸만 넣을 수 있어요.")
    }
}
