package com.hirelog.api.company.application

import com.hirelog.api.job.domain.type.CompanyDomain

/**
 * 업종 태그와 소개글 앞부분의 낱말로 도메인을 정함
 *
 * 원티드 업종은 거의 «IT, 컨텐츠» 라 쓰지 않음. 가장 많이 맞은 도메인이 하나뿐일 때만 정하고, 아니면 비움
 */
object CompanyDomainClassifier {
    // 영문 줄임말의 앞뒤 조건은 through, bottom, enterprise, fulfillment, biotech 속 글자를 빼는 것. HRM, sLLM, AIoT, IIoT 는 셈
    private val WORDS =
        mapOf(
            CompanyDomain.FINTECH to "핀테크|간편결제|결제 (?:서비스|플랫폼|솔루션)|송금|대출|은행|뱅크|보험|증권|자산관리|금융",
            CompanyDomain.E_COMMERCE to "이커머스|커머스|쇼핑|온라인 판매|오픈마켓|셀러",
            CompanyDomain.FOOD_DELIVERY to "음식 배달|배달 (?:앱|플랫폼|서비스)|맛집|레스토랑|외식|푸드테크",
            CompanyDomain.LOGISTICS to "물류|풀필먼트|택배|화물|운송",
            CompanyDomain.MOBILITY to "모빌리티|자율주행|차량|주차|택시|전기차",
            CompanyDomain.HEALTHCARE to "헬스케어|의료|병원|환자|진단|제약|바이오|건강(?!한|하)|심리 상담|멘탈",
            CompanyDomain.EDTECH to "에듀테크|교육|학습|강의|학생",
            CompanyDomain.GAME to "게임",
            CompanyDomain.MEDIA_CONTENT to "웹툰|웹소설|음악|영상 콘텐츠|방송|(?<![a-z])OTT(?![a-z])|미디어|팬덤|아티스트",
            CompanyDomain.SOCIAL_COMMUNITY to "커뮤니티|소셜|데이팅",
            CompanyDomain.TRAVEL_ACCOMMODATION to "여행|숙박|호텔|항공|관광",
            CompanyDomain.REAL_ESTATE to "부동산|프롭테크|임대|인테리어",
            CompanyDomain.HR_RECRUITING to "채용 (?:플랫폼|솔루션|서비스)|인사 관리|(?<![a-z])HR",
            CompanyDomain.AD_MARKETING to "광고|마케팅|애드테크",
            CompanyDomain.AI_ML to "인공지능|머신러닝|딥러닝|생성형|LLM(?!ent)",
            CompanyDomain.CLOUD_INFRA to "클라우드|데이터센터|호스팅",
            CompanyDomain.SECURITY to "정보보안|보안 (?:솔루션|기업|전문)|사이버 보안|인증 보안",
            CompanyDomain.ENTERPRISE_SW to "(?<![a-z])ERP|그룹웨어|협업 ?툴|SaaS|업무 자동화",
            CompanyDomain.BLOCKCHAIN_CRYPTO to "블록체인|가상자산|암호화폐|NFT",
            CompanyDomain.MANUFACTURING_IOT to "스마트팩토리|제조|(?<![b-hj-z])IoT|사물인터넷|로봇|반도체",
            CompanyDomain.PUBLIC_SECTOR to "공공기관|정부 기관|지자체",
        ).mapValues { DomainWords(it.value.lowercase()) }

    // 소개글 뒤쪽은 고객사, 수상 이력, 복지라 하는 일과 다른 낱말이 많음
    private const val LEAD_LENGTH = 300

    // 나머지 태그는 복지, 규모, 투자(«건강검진지원», «단체보험»)
    private val INDUSTRY_TAG = Regex("(?:산업|업계)$")

    // AI 와 SaaS 는 다른 도메인의 회사도 흔히 씀
    private val BROAD = setOf(CompanyDomain.AI_ML, CompanyDomain.ENTERPRISE_SW, CompanyDomain.CLOUD_INFRA)

    fun classify(
        tags: List<String>,
        description: String?,
    ): CompanyDomain? {
        val industries = tags.filter(INDUSTRY_TAG::containsMatchIn)
        val text = (industries + listOfNotNull(description?.let(::leadOf))).joinToString("\n").lowercase()
        val counts = WORDS.mapValues { (_, words) -> words.countIn(text) }.filterValues { it > 0 }
        return topOf(counts - BROAD) ?: topOf(counts.filterKeys { it in BROAD }).takeIf { (counts - BROAD).isEmpty() }
    }

    // 잘린 낱말이 «건강한» 의 «건강» 처럼 다른 낱말로 세어지지 않게 마지막 빈칸에서 자름
    private fun leadOf(description: String): String {
        if (description.length <= LEAD_LENGTH) return description
        val lead = description.take(LEAD_LENGTH)
        val end = lead.indexOfLast(Char::isWhitespace)
        return if (end < 0) lead else lead.take(end)
    }

    private fun topOf(counts: Map<CompanyDomain, Int>): CompanyDomain? {
        val most = counts.values.maxOrNull() ?: return null
        return counts.filterValues { it == most }.keys.singleOrNull()
    }
}

/** 회사 필터는 저장한 회사 전부를 판별함. 낱말의 앞 글자들이 글에 있을 때만 느린 정규식을 돌림 */
private class DomainWords(
    pattern: String,
) {
    private val regex = Regex(pattern)
    private val starts = pattern.replace(OPTIONAL_PART, "").split("|")

    fun countIn(text: String): Int = if (starts.any { it in text }) regex.findAll(text).count() else 0

    private companion object {
        // 묶음 «(?:가|나)», 앞뒤 조건 «(?!가)» 와 있어도 없어도 되는 빈칸부터 그 낱말의 끝까지
        val OPTIONAL_PART = Regex("""\(\?[^)]*\)| \?[^|]*""")
    }
}
