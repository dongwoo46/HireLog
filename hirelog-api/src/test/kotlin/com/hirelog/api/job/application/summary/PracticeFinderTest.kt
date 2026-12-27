package com.hirelog.api.job.application.summary

import com.hirelog.api.job.domain.type.TechPractice
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("공고 글에서 개발 방식 찾기 테스트")
class PracticeFinderTest {
    private fun found(vararg lines: String) = PracticeFinder.find(lines.toList()).map { it.practice }

    @ParameterizedTest
    @CsvSource(
        delimiter = '>',
        value = [
            "모놀리식 시스템을 MSA로 나눠요 > MSA",
            "마이크로서비스 아키텍처를 운영합니다 > MSA",
            "대용량 트래픽을 처리하는 서버 개발 > LARGE_TRAFFIC",
            "동시성 이슈를 해결해 본 분 > LARGE_TRAFFIC",
            "Kafka를 이용한 처리 경험 > MESSAGE_QUEUE",
            "이벤트 기반 아키텍처 경험 > MESSAGE_QUEUE",
            "k8s에서 서비스를 운영해요 > CONTAINER_ORCHESTRATION",
            "실시간 데이터 처리 경험 > REALTIME",
            "Redis를 써 보신 분 > DISTRIBUTED_STORAGE",
            "CI/CD 파이프라인 구축 > CI_CD",
            "서비스 모니터링과 장애 대응 > OBSERVABILITY",
            "코드 리뷰 문화에 익숙한 분 > TEST_AND_REVIEW",
            "Airflow로 ETL을 만들어요 > DATA_PIPELINE",
        ],
    )
    @DisplayName("조사가 붙은 낱말도 찾는다")
    fun findsPractice(
        line: String,
        practice: TechPractice,
    ) {
        assertThat(found(line)).contains(practice)
    }

    @ParameterizedTest
    @CsvSource(
        value = [
            "트래픽 확보를 위한 광고를 운영합니다",
            "시장 동향을 모니터링합니다",
            "팀원과 실시간 소통이 가능한 분",
            "MSAccess 로 자료를 정리합니다",
            "광고 트래픽을 분석하는 마케터",
            "캐시백 혜택을 기획합니다",
            "SPARKLING 브랜드의 마케팅",
            "대용량 파일을 정리하는 습관은 필요 없어요 ETLAND",
        ],
    )
    @DisplayName("다른 뜻으로 쓴 낱말은 찾지 않는다")
    fun ignoresOtherMeanings(line: String) {
        assertThat(found(line)).isEmpty()
    }

    @Test
    @DisplayName("방식마다 처음 나온 줄을 글머리만 떼고 그대로 준다")
    fun keepsSentence() {
        val findings = PracticeFinder.find(listOf("• Kafka 기반 처리 경험\n- RabbitMQ 경험", "· MSA 전환 경험"))

        assertThat(findings.map { it.practice }).containsExactly(TechPractice.MSA, TechPractice.MESSAGE_QUEUE)
        assertThat(findings.map { it.sentence }).containsExactly("MSA 전환 경험", "Kafka 기반 처리 경험")
    }

    @Test
    @DisplayName("이용자 수와 처리량은 숫자가 있는 줄만 세 개까지 그대로 준다")
    fun findsScale() {
        val scale =
            PracticeFinder.scaleSentences(
                listOf(
                    "하루 5천만 건의 이벤트를 처리해요\nMAU 100만 서비스\n대용량 트래픽 처리",
                    "초당 3,000 TPS 를 견뎌요\n누적 1,200만 명의 사용자\n매출 100억 달성",
                ),
            )

        assertThat(scale).containsExactly("하루 5천만 건의 이벤트를 처리해요", "MAU 100만 서비스", "초당 3,000 TPS 를 견뎌요")
    }

    @Test
    @DisplayName("긴 소개 문단은 수치가 든 문장만 잘라 준다")
    fun cutsScaleSentence() {
        val scale =
            PracticeFinder.scaleSentences(
                listOf("전세계 1,400만명이 쓰는 서비스예요. 지금까지 940억 원을 유치했어요.\n• 누적 다운로드 800만 +"),
            )

        assertThat(scale).containsExactly("전세계 1,400만명이 쓰는 서비스예요.", "누적 다운로드 800만 +")
    }
}
