package com.hirelog.api.company.application.port

/** 회사 목록 검색 색인 */
interface CompanySearchPort {
    /** keyword 가 비면 이름 순서, 있으면 잘 맞는 순서 */
    fun search(
        keyword: String,
        criteria: CompanySearchCriteria,
        page: Int,
        size: Int,
    ): CompanySearchHits

    fun save(company: CompanyDocument)

    /**
     * 색인을 read 가 돌려준 회사들로 맞춤
     *
     * 지우는 대상은 read 앞에 색인에 있던 문서뿐. 읽는 사이에 추가된 회사 보존
     */
    fun replaceAll(read: () -> List<CompanyDocument>)
}

/** 비어 있는 항목은 거르지 않음. 같은 항목의 구간은 하나라도, 다른 항목은 모두 맞아야 함 */
data class CompanySearchCriteria(
    val industry: String? = null,
    val employees: List<LongRange> = emptyList(),
    val sales: List<LongRange> = emptyList(),
    val minSalary: Long? = null,
)

data class CompanySearchHits(
    val ids: List<Long>,
    val total: Long,
)

data class CompanyDocument(
    val id: Long,
    val name: String,
    /** 원티드에 적힌 이름처럼 같은 회사를 부르는 다른 이름 */
    val aliases: List<String> = emptyList(),
    val industry: String? = null,
    /** 소개글, 태그, 주소 */
    val texts: List<String> = emptyList(),
    val employees: Long? = null,
    /** 원 단위 */
    val sales: Long? = null,
    /** 평균 연봉, 없으면 추정 연봉 */
    val salary: Long? = null,
)
