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
}
