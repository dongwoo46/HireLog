package com.hirelog.api.job.application.summary.pipeline

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("PositionClassifier 테스트")
class PositionClassifierTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(
        "백엔드 개발자 (결제팀), Backend Engineer",
        "[AI팀] 서버 개발자, Backend Engineer",
        "Java/Spring 개발자, Backend Engineer",
        "풀스택 엔지니어, Fullstack Engineer",
        "프론트엔드·백엔드 개발자, Fullstack Engineer",
        "데이터 플랫폼 백엔드 엔지니어, Backend Engineer",
        "데이터 엔지니어, Data Engineer",
        "데이터 분석가, Data Analyst",
        "데이터 사이언티스트, Data Scientist",
        "머신러닝 엔지니어, Machine Learning Engineer",
        "AI 에이전트 엔지니어, AI Engineer",
        "DevOps Engineer, DevOps Engineer",
        "PM·PO, Product Manager",
        "프로덕트 오너, Product Owner",
        "시니어 PO, Product Owner",
        "프로젝트 매니저, Project Manager",
        "서비스 기획자, Service Planner",
        "AX 컨설턴트, AX Consultant",
        "AI 전환 전략가 (Echo FDE), AX Consultant",
        "Forward Deployed Engineer, Solutions Engineer",
        "JavaScript 프론트엔드 개발자, Frontend Engineer",
        "시스템 엔지니어(시니어), System Engineer",
        "Robot System Engineer, Robotics Engineer",
        "로봇AI SW 개발자, Robotics Engineer",
        "자율주행 소프트웨어 엔지니어, Robotics Engineer",
        "내비게이션 엔지니어, Robotics Engineer",
        "로봇 관제 백엔드 개발자, Backend Engineer",
    )
    fun classifyByTitle(
        title: String,
        expected: String,
    ) {
        assertThat(PositionClassifier.classify(listOf(title))).isEqualTo(expected)
    }

    @Test
    @DisplayName("제목으로 모르면 다음 단서인 직무 분류로 정한다")
    fun fallsBackToNextClue() {
        assertThat(PositionClassifier.classify(listOf("Software Engineer", "서버 개발자")))
            .isEqualTo("Backend Engineer")
    }

    @Test
    @DisplayName("로봇 직무는 직무 태그가 AI 여도 제목을 따른다")
    fun robotTitleBeatsAiTag() {
        assertThat(PositionClassifier.classify(listOf("Mobile Robot Engineer", "머신러닝 엔지니어")))
            .isEqualTo("Robotics Engineer")
    }

    @Test
    @DisplayName("단서가 없으면 미분류로 두고 추측하지 않는다")
    fun unknownWhenNoClue() {
        assertThat(PositionClassifier.classify(listOf("신규 멤버 모집"))).isEqualTo("UNKNOWN")
    }

    @Test
    @DisplayName("다른 낱말 속 글자는 직무로 보지 않는다")
    fun ignoresPartialWords() {
        assertThat(PositionClassifier.classify(listOf("Support Specialist, Email Operations")))
            .isEqualTo("UNKNOWN")
    }
}
