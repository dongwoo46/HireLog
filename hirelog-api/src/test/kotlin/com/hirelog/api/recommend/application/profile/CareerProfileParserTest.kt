package com.hirelog.api.recommend.application.profile

import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.hirelog.api.recommend.domain.CareerProfile
import com.hirelog.api.recommend.domain.CareerTopic
import com.hirelog.api.recommend.domain.InterestSkill
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.time.LocalDate
import java.util.Base64

@DisplayName("프로필 파일 검사 테스트")
class CareerProfileParserTest {
    private val parser = CareerProfileParser(mapper)

    @Test
    @DisplayName("맥북 도구가 만든 모양의 파일을 읽는다")
    fun readsProfile() {
        val profile = parser.parse(profileBytes())

        assertThat(profile.createdOn).isEqualTo(LocalDate.of(2026, 12, 27))
        assertThat(profile.vectors.interestRequirement).hasSize(1 * CareerProfile.DIMENSION * 2)
        assertThat(profile.topics.map { it.topic }).containsExactlyElementsOf(CareerTopic.entries)
        assertThat(profile.skills).containsExactly(InterestSkill("kotlin", 3), InterestSkill("kafka", 1))
    }

    @Test
    @DisplayName("Python 도구가 실제로 쓴 파일을 그대로 읽는다")
    fun readsFileFromTool() {
        val profile = parser.parse(javaClass.getResource("/recommend/career-profile.json")!!.readBytes())

        assertThat(profile.vectors.interestWork).hasSize(2 * CareerProfile.DIMENSION * 2)
        assertThat(profile.topics.map { it.demand }).allMatch { it in 0.0..1.0 }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("brokenProfiles")
    @DisplayName("정해 둔 칸과 숫자가 아니면 거절하고, 넣은 값을 메시지에 싣지 않는다")
    fun rejectsOthers(broken: Broken) {
        assertThatThrownBy { parser.parse(profileBytes(broken.change)) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasNoCause()
            .hasMessageNotContaining(SECRET)
    }

    @ParameterizedTest
    @ValueSource(strings = ["null", "", "{", "[]"])
    @DisplayName("파일 전체가 객체가 아니면 거절한다")
    fun rejectsOtherBodies(body: String) {
        assertThatThrownBy { parser.parse(body.toByteArray()) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    @DisplayName("파일 뒤에 다른 글이 붙어 있으면 거절한다")
    fun rejectsTrailingText() {
        assertThatThrownBy { parser.parse(profileBytes() + " {}".toByteArray()) }.isInstanceOf(IllegalArgumentException::class.java)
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

        private fun ones(values: Int) = ByteArray(values * 2) { if (it % 2 == 1) 0x3C else 0 }

        /** 분류기 칸 하나를 채운 글자. float16 으로는 모두 유한한 수 */
        private fun words(
            text: String,
            values: Int,
        ) = text.toByteArray().let { word -> encode(ByteArray(values * 2) { word[it % word.size] }) }

        fun profileBytes(change: (ObjectNode) -> Unit = {}): ByteArray = mapper.writeValueAsBytes(profileJson().also(change))

        private fun profileJson(): ObjectNode {
            val topics = CareerTopic.entries.size
            return mapper.valueToTree(
                mapOf(
                    "kind" to CareerProfile.KIND,
                    "version" to CareerProfile.VERSION,
                    "model" to CareerProfile.MODEL,
                    "createdOn" to "2026-12-27",
                    "vectors" to mapOf("interestWork" to unitRows(3), "interestRequirement" to unitRows(1)),
                    "topics" to CareerTopic.entries.map { mapOf("topic" to it.name, "demand" to 0.5, "gap" to 1) },
                    "classifier" to
                        mapOf(
                            "mean" to zeros(CareerProfile.DIMENSION),
                            "scale" to ones(CareerProfile.DIMENSION),
                            "coefficients" to zeros(topics * CareerProfile.DIMENSION),
                            "intercepts" to zeros(topics),
                        ),
                    "skills" to listOf(mapOf("skill" to "kotlin", "postings" to 3), mapOf("skill" to "kafka", "postings" to 1)),
                ),
            )
        }

        private fun ObjectNode.child(name: String) = get(name) as ObjectNode

        private fun ObjectNode.topic(index: Int) = get("topics").get(index) as ObjectNode

        private fun ObjectNode.skill(index: Int) = get("skills").get(index) as ObjectNode

        private fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)

        @JvmStatic
        fun brokenProfiles() =
            listOf(
                Broken("회사명 칸") { it.put("company", SECRET) },
                Broken("벡터 칸의 제목") { it.child("vectors").put("titles", SECRET) },
                Broken("주제 칸의 문장") { it.topic(0).put("sentence", SECRET) },
                Broken("분류기 칸의 메모") { it.child("classifier").put("note", SECRET) },
                Broken("뺀 커리어 벡터") { it.child("vectors").put("career", encode(unitRows(1))) },
                Broken("빠진 벡터") { it.child("vectors").remove("interestWork") },
                Broken("빈 벡터") { it.child("vectors").put("interestWork", "") },
                Broken("벡터 자리의 글자") { it.child("vectors").put("interestWork", SECRET) },
                Broken("길이만 맞춘 글자") {
                    val text = SECRET.toByteArray().let { word -> ByteArray(CareerProfile.DIMENSION * 2) { i -> word[i % word.size] } }
                    it.child("vectors").put("interestWork", encode(text))
                },
                Broken("길이가 틀린 분류기") { it.child("classifier").put("intercepts", encode(zeros(3))) },
                Broken("평균 자리의 한글") { it.child("classifier").put("mean", words(SECRET, CareerProfile.DIMENSION)) },
                Broken("폭 자리의 영어") { it.child("classifier").put("scale", words("Built the system. ", CareerProfile.DIMENSION)) },
                Broken("계수 자리의 영어") {
                    val values = CareerTopic.entries.size * CareerProfile.DIMENSION
                    it.child("classifier").put("coefficients", words("Built the system. ", values))
                },
                Broken("절편 자리의 영어") { it.child("classifier").put("intercepts", words("Built the system. ", CareerTopic.entries.size)) },
                Broken("폭이 0") { it.child("classifier").put("scale", encode(zeros(CareerProfile.DIMENSION))) },
                Broken("빠진 점수") { it.topic(0).remove("gap") },
                Broken("null 점수") { it.topic(0).putNull("demand") },
                Broken("글자로 적은 점수") { it.topic(0).put("gap", "0.5") },
                Broken("빈 글자 점수") { it.topic(0).put("gap", "") },
                Broken("순번으로 적은 주제") { it.topic(0).put("topic", 0) },
                Broken("글자로 적은 version") { it.put("version", "1") },
                Broken("소수 version") { it.put("version", 1.9) },
                Broken("숫자 날짜") { it.put("createdOn", 20000) },
                Broken("시각이 붙은 날짜") { it.put("createdOn", "2026-12-27T10:00:00") },
                Broken("판이 없는 모델 이름") { it.put("model", "intfloat/multilingual-e5-small") },
                Broken("모르는 주제") { it.topic(0).put("topic", SECRET) },
                Broken("같은 주제 두 번") { it.topic(1).put("topic", CareerTopic.entries.first().name) },
                Broken("범위를 넘은 점수") { it.topic(0).put("gap", 1.5) },
                Broken("다른 모델") { it.put("model", SECRET) },
                Broken("날짜가 아님") { it.put("createdOn", SECRET) },
                Broken("기술 자리의 회사명") { it.skill(0).put("skill", SECRET) },
                Broken("기술 칸의 문장") { it.skill(0).put("sentence", SECRET) },
                Broken("같은 기술 두 번") { it.skill(1).put("skill", "kotlin") },
                Broken("0건인 기술") { it.skill(0).put("postings", 0) },
                Broken("빠진 기술 칸") { it.remove("skills") },
                Broken("다른 파일") { it.put("kind", SECRET) },
            )
    }
}
