package com.hirelog.api.company.application

import com.hirelog.api.job.domain.type.CompanyDomain
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("회사 도메인 판별 테스트")
class CompanyDomainClassifierTest {
    @Test
    @DisplayName("태그와 소개글에서 가장 많이 맞은 도메인을 고른다")
    fun picksMostMatched() {
        assertThat(CompanyDomainClassifier.classify(listOf("이커머스산업"), null)).isEqualTo(CompanyDomain.E_COMMERCE)
        assertThat(CompanyDomainClassifier.classify(emptyList(), "화물 운송과 물류 창고를 잇는 회사예요. 결제 서비스도 있어요."))
            .isEqualTo(CompanyDomain.LOGISTICS)
    }

    @Test
    @DisplayName("AI 를 쓰는 다른 도메인의 회사는 그 도메인으로 본다")
    fun prefersSpecificDomain() {
        assertThat(CompanyDomainClassifier.classify(emptyList(), "인공지능과 딥러닝으로 병원의 진단을 도와요")).isEqualTo(CompanyDomain.HEALTHCARE)
        assertThat(CompanyDomainClassifier.classify(emptyList(), "생성형 인공지능 모델을 만들어요")).isEqualTo(CompanyDomain.AI_ML)
    }

    @Test
    @DisplayName("맞는 낱말이 없거나 둘 이상이 똑같이 맞으면 비운다")
    fun leavesUnclearEmpty() {
        assertThat(CompanyDomainClassifier.classify(listOf("스톡옵션"), "좋은 팀이에요")).isNull()
        assertThat(CompanyDomainClassifier.classify(emptyList(), "게임과 여행")).isNull()
        assertThat(CompanyDomainClassifier.classify(emptyList(), "게임과 여행에 인공지능을 써요")).isNull()
        assertThat(CompanyDomainClassifier.classify(emptyList(), null)).isNull()
    }

    @Test
    @DisplayName("복지 태그는 도메인으로 보지 않는다")
    fun ignoresBenefitTags() {
        assertThat(CompanyDomainClassifier.classify(listOf("건강검진지원", "단체보험", "대출지원"), "기업의 의사결정을 돕는 회사예요")).isNull()
        assertThat(CompanyDomainClassifier.classify(listOf("건강검진지원", "금융업계"), null)).isEqualTo(CompanyDomain.FINTECH)
    }

    @Test
    @DisplayName("소개글 뒤쪽의 고객사와 복지는 보지 않는다")
    fun readsOnlyLead() {
        val lead = "인공지능 번역 엔진을 만들어요. ".padEnd(300, '.')

        assertThat(CompanyDomainClassifier.classify(emptyList(), lead + "고객사: 은행, 증권, 보험. 복지: 교육비 지원")).isEqualTo(CompanyDomain.AI_ML)
    }

    @Test
    @DisplayName("영어 단어 속 글자는 줄임말로 보지 않는다")
    fun ignoresLettersInsideEnglishWords() {
        assertThat(CompanyDomainClassifier.classify(emptyList(), "We grow through trust")).isNull()
        assertThat(CompanyDomainClassifier.classify(emptyList(), "A bottom-up team")).isNull()
        assertThat(CompanyDomainClassifier.classify(emptyList(), "An enterprise company")).isNull()
        assertThat(CompanyDomainClassifier.classify(emptyList(), "HR테크 회사예요")).isEqualTo(CompanyDomain.HR_RECRUITING)
        assertThat(CompanyDomainClassifier.classify(emptyList(), "중소기업용 ERP를 만들어요")).isEqualTo(CompanyDomain.ENTERPRISE_SW)
    }

    @Test
    @DisplayName("꾸미는 말 «건강한» 과 업무 도구 «메신저» 는 도메인으로 보지 않는다")
    fun ignoresGeneralWords() {
        assertThat(CompanyDomainClassifier.classify(emptyList(), "기업의 건강한 성장을 도와요")).isNull()
        assertThat(CompanyDomainClassifier.classify(emptyList(), "전화와 메신저로 하던 주문을 모아요")).isNull()
        assertThat(CompanyDomainClassifier.classify(emptyList(), "매일의 건강 기록을 관리해요")).isEqualTo(CompanyDomain.HEALTHCARE)
    }

    @Test
    @DisplayName("줄임말에 영문자가 붙은 HRM, HRTech, sLLM, AIoT 도 센다")
    fun countsCompoundAbbreviations() {
        assertThat(CompanyDomainClassifier.classify(emptyList(), "클라우드 HRM 솔루션이에요")).isEqualTo(CompanyDomain.HR_RECRUITING)
        assertThat(CompanyDomainClassifier.classify(emptyList(), "HRTech 회사예요")).isEqualTo(CompanyDomain.HR_RECRUITING)
        assertThat(CompanyDomainClassifier.classify(emptyList(), "sLLM을 만들어요")).isEqualTo(CompanyDomain.AI_ML)
        assertThat(CompanyDomainClassifier.classify(emptyList(), "AIoT 기기를 만들어요")).isEqualTo(CompanyDomain.MANUFACTURING_IOT)
        assertThat(CompanyDomainClassifier.classify(emptyList(), "클라우드 IIoT 솔루션이에요")).isEqualTo(CompanyDomain.MANUFACTURING_IOT)
    }

    @Test
    @DisplayName("biotech 속 iot 와 fulfillment 속 llm 은 세지 않는다")
    fun ignoresIotAndLlmInsideEnglishWords() {
        assertThat(CompanyDomainClassifier.classify(emptyList(), "AI Biotech 기업")).isNull()
        assertThat(CompanyDomainClassifier.classify(emptyList(), "Fulfillment for sellers")).isNull()
    }

    @Test
    @DisplayName("건강검진이 하는 일이면 헬스케어로 본다")
    fun countsCheckupInDescription() {
        assertThat(CompanyDomainClassifier.classify(emptyList(), "건강검진 예약을 도와요")).isEqualTo(CompanyDomain.HEALTHCARE)
    }

    @Test
    @DisplayName("앞부분의 경계에 걸려 잘린 낱말은 세지 않는다")
    fun ignoresWordCutAtLeadEnd() {
        val lead = "회사를 소개해요.".padEnd(297, '.') + " "

        assertThat(CompanyDomainClassifier.classify(emptyList(), lead + "건강한 성장을 도와요")).isNull()
    }

    @Test
    @DisplayName("줄바꿈으로만 이은 긴 글도 앞 300자를 읽는다")
    fun readsLeadSeparatedByNewlines() {
        val description = "게임 회사\n핀테크\n송금\n대출\n" + "가나다라\n".repeat(100)

        assertThat(CompanyDomainClassifier.classify(emptyList(), description)).isEqualTo(CompanyDomain.FINTECH)
    }
}
