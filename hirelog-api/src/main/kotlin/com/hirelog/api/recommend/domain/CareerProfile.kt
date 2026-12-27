package com.hirelog.api.recommend.domain

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 맥북에서 만들어 올린 관심 공고와 커리어의 벡터
 *
 * 형식과 범위는 수집기 profile_file.py 와 같음. 회사명이나 문장이 실수로 섞이지 않게 모두 확인
 */
data class CareerProfile(
    val kind: String,
    val version: Int,
    val model: String,
    val createdOn: LocalDate,
    val vectors: ProfileVectors,
    val topics: List<TopicNeed>,
    val classifier: TopicClassifier,
    val skills: List<InterestSkill>,
) {
    init {
        require(kind == KIND && version == VERSION) { "프로필 도구가 만든 파일이 아니에요." }
        require(model == MODEL) { "다른 모델로 만든 파일이에요. 도구를 최신으로 받아 다시 만들어 주세요." }
        require(topics.map { it.topic } == CareerTopic.entries) { "주제 목록이 맞지 않아요." }
        require(skills.distinctBy { it.skill }.size == skills.size) { "같은 기술이 두 번 들어 있어요." }
    }

    companion object {
        const val KIND = "hirelog-career-profile"
        const val VERSION = 2

        // 수집기 embedding_model.py 의 MODEL_KEY. 판이 다르면 비교할 수 없음
        const val MODEL = "intfloat/multilingual-e5-small@614241f6"
        const val DIMENSION = 384
    }
}

/** 384차원 float16(리틀 엔디언)을 줄마다 이어 붙인 값 */
class ProfileVectors(
    val interestWork: ByteArray,
    val interestRequirement: ByteArray,
    val career: ByteArray,
) {
    init {
        require(listOf(interestWork, interestRequirement, career).all(::isUnitRows)) { "벡터가 아닌 값이 들어 있어요." }
    }

    private fun isUnitRows(bytes: ByteArray): Boolean =
        bytes.size in ROW_BYTES..MAX_ROWS * ROW_BYTES &&
            bytes.size % ROW_BYTES == 0 &&
            bytes.toFloats().asSequence().chunked(CareerProfile.DIMENSION).all { row ->
                abs(sqrt(row.sumOf { it.toDouble() * it }) - 1) <= NORM_TOLERANCE
            }

    companion object {
        private const val ROW_BYTES = CareerProfile.DIMENSION * Short.SIZE_BYTES
        private const val MAX_ROWS = 5_000
        private const val NORM_TOLERANCE = 0.01
    }
}

/** 관심 공고가 요구하는 정도와 내게 부족한 정도. 가장 큰 주제가 1 */
data class TopicNeed(
    val topic: CareerTopic,
    val demand: Double,
    val gap: Double,
) {
    init {
        require(demand in 0.0..1.0 && gap in 0.0..1.0) { "주제 점수가 0에서 1 사이가 아니에요." }
    }
}

/** 관심 공고에 나온 기술과 그 기술이 나온 공고 수 */
data class InterestSkill(
    val skill: String,
    val postings: Int,
) {
    init {
        require(skill in KNOWN_SKILLS) { "기술 사전에 없는 이름이 들어 있어요." }
        require(postings > 0) { "기술이 나온 공고 수가 1보다 작아요." }
    }

    private companion object {
        // 수집기 기술 사전의 대표 표기. 회사명이나 문장이 기술 이름 자리에 들어가지 않게 막음
        val KNOWN_SKILLS =
            InterestSkill::class.java
                .getResource("/recommend/skill-names.txt")!!
                .readText()
                .lines()
                .filter(String::isNotEmpty)
                .toSet()
    }
}

/** 줄 벡터의 주제를 가리는 계수. 값은 float16 이고 주제 순서는 CareerTopic */
class TopicClassifier(
    val mean: ByteArray,
    val scale: ByteArray,
    val coefficients: ByteArray,
    val intercepts: ByteArray,
) {
    init {
        val topics = CareerTopic.entries.size
        val isValid =
            hasValues(mean, CareerProfile.DIMENSION, -1f..1f) &&
                hasValues(scale, CareerProfile.DIMENSION, MIN_SCALE..1f) &&
                hasValues(coefficients, topics * CareerProfile.DIMENSION, -MAX_COEFFICIENT..MAX_COEFFICIENT) &&
                hasValues(intercepts, topics, -MAX_INTERCEPT..MAX_INTERCEPT)
        require(isValid) { "주제 분류기의 값이 맞지 않아요." }
    }

    // NaN 은 어느 범위에도 들지 않음
    private fun hasValues(
        bytes: ByteArray,
        count: Int,
        range: ClosedFloatingPointRange<Float>,
    ): Boolean = bytes.size == count * Short.SIZE_BYTES && bytes.toFloats().all { it in range }

    companion object {
        // 실제 값은 평균 0.1, 폭 0.03, 계수 0.3, 절편 4 안쪽(2026-12-27). 글자를 숫자로 읽으면 수천이라 걸림
        private const val MIN_SCALE = 1e-6f
        private const val MAX_COEFFICIENT = 10f
        private const val MAX_INTERCEPT = 100f
    }
}

private fun ByteArray.toFloats(): FloatArray {
    val values = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    return FloatArray(values.remaining()) { java.lang.Float.float16ToFloat(values[it]) }
}
