package com.hirelog.api.recommend.application.profile

import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.recommend.domain.CareerProfile
import com.hirelog.api.recommend.domain.CareerTopic
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.time.LocalDate
import java.util.Base64

@DisplayName("프로필 파일 검사 테스트")
class CareerProfileParserTest {
    private val parser = CareerProfileParser(mapper)

    @Test
    @DisplayName("맥북 도구가 만든 모양의 파일을 읽는다")
    fun readsProfile() {
        val profile = parser.parse(profileJson())

        assertThat(profile.createdOn).isEqualTo(LocalDate.of(2026, 12, 27))
        assertThat(profile.vectors.career).hasSize(2 * CareerProfile.DIMENSION * 2)
        assertThat(profile.topics.map { it.topic }).containsExactlyElementsOf(CareerTopic.entries)
    }

    @Test
    @DisplayName("Python 도구가 실제로 쓴 파일을 그대로 읽는다")
    fun readsFileFromTool() {
        val file = mapper.readTree(javaClass.getResource("/recommend/career-profile.json"))

        val profile = parser.parse(file)

        assertThat(profile.vectors.interestWork).hasSize(2 * CareerProfile.DIMENSION * 2)
        assertThat(profile.topics.map { it.demand }).allMatch { it in 0.0..1.0 }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("brokenProfiles")
    @DisplayName("정해 둔 칸과 숫자가 아니면 거절하고, 넣은 값을 메시지에 싣지 않는다")
    fun rejectsOthers(broken: Broken) {
        val body = profileJson().also(broken.change)

        assertThatThrownBy { parser.parse(body) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasNoCause()
            .hasMessageNotContaining(SECRET)
    }

    class Broken(
        private val name: String,
        val change: (ObjectNode) -> Unit,
    ) {
        override fun toString() = name
    }

    companion object {
        private const val SECRET = "예시회사"
        private val mapper = jacksonObjectMapper().registerModule(JavaTimeModule())

        /** 1.0 하나와 0 으로 채운 길이 1 벡터. float16 의 1.0 은 0x3C00 */
        private fun unitRows(count: Int) =
            ByteArray(count * CareerProfile.DIMENSION * 2).also { bytes ->
                repeat(count) { bytes[it * CareerProfile.DIMENSION * 2 + 1] = 0x3C }
            }

        private fun zeros(values: Int) = ByteArray(values * 2)

        fun profileJson(): ObjectNode {
            val topics = CareerTopic.entries.size
            return mapper.valueToTree(
                mapOf(
                    "kind" to CareerProfile.KIND,
                    "version" to CareerProfile.VERSION,
                    "model" to CareerProfile.MODEL,
                    "createdOn" to "2026-12-27",
                    "vectors" to mapOf("interestWork" to unitRows(3), "interestRequirement" to unitRows(1), "career" to unitRows(2)),
                    "topics" to CareerTopic.entries.map { mapOf("topic" to it.name, "demand" to 0.5, "gap" to 1) },
                    "classifier" to
                        mapOf(
                            "mean" to zeros(CareerProfile.DIMENSION),
                            "scale" to zeros(CareerProfile.DIMENSION),
                            "coefficients" to zeros(topics * CareerProfile.DIMENSION),
                            "intercepts" to zeros(topics),
                        ),
                ),
            )
        }

        private fun ObjectNode.child(name: String) = get(name) as ObjectNode

        private fun ObjectNode.topic(index: Int) = get("topics").get(index) as ObjectNode

        private fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)

        @JvmStatic
        fun brokenProfiles() =
            listOf(
                Broken("회사명 칸") { it.put("company", SECRET) },
                Broken("벡터 칸의 제목") { it.child("vectors").put("titles", SECRET) },
                Broken("주제 칸의 문장") { it.topic(0).put("sentence", SECRET) },
                Broken("분류기 칸의 메모") { it.child("classifier").put("note", SECRET) },
                Broken("빠진 벡터") { it.child("vectors").remove("career") },
                Broken("빈 벡터") { it.child("vectors").put("career", "") },
                Broken("벡터 자리의 글자") { it.child("vectors").put("career", SECRET) },
                Broken("길이만 맞춘 글자") {
                    val text = SECRET.toByteArray().let { word -> ByteArray(CareerProfile.DIMENSION * 2) { i -> word[i % word.size] } }
                    it.child("vectors").put("career", encode(text))
                },
                Broken("길이가 틀린 분류기") { it.child("classifier").put("intercepts", encode(zeros(3))) },
                Broken("모르는 주제") { it.topic(0).put("topic", SECRET) },
                Broken("같은 주제 두 번") { it.topic(1).put("topic", CareerTopic.entries.first().name) },
                Broken("범위를 넘은 점수") { it.topic(0).put("gap", 1.5) },
                Broken("다른 모델") { it.put("model", SECRET) },
                Broken("날짜가 아님") { it.put("createdOn", SECRET) },
                Broken("다른 파일") { it.put("kind", SECRET) },
            )
    }
}
