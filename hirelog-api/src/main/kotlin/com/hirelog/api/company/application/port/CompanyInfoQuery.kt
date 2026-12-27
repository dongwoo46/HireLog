package com.hirelog.api.company.application.port

import java.time.LocalDateTime

interface CompanyInfoQuery {
    /** 공고 주소로 찾은 회사. 원티드 정보를 아직 모으지 않았으면 null */
    fun findByPostingUrl(postingUrl: String): CompanyRecord?

    /** 원티드 정보를 모았거나 국민연금에서 고른 회사 */
    fun findById(id: Long): CompanyRecord?

    /** 원티드 정보를 모은 회사. 이름 순서 */
    fun findPage(
        name: String?,
        page: Int,
        size: Int,
    ): List<CompanyRecord>

    fun count(name: String?): Long

    /** 원티드 정보를 모은 회사. 이름 순서 */
    fun findByIds(ids: Collection<Long>): List<CompanyRecord>

    /** 원티드 정보를 모은 회사 전부. 이름 순서 */
    fun findAll(): List<CompanyRecord>

    /** 공고 번호마다 그 회사. 회사를 모르는 공고는 빠짐 */
    fun findByPostingIds(postingIds: Collection<Long>): Map<Long, CompanyRecord>

    fun findPostingIds(companyIds: Collection<Long>): List<Long>
}

data class CompanyRecord(
    val id: Long,
    val name: String,
    val sources: List<CompanySourceRecord>,
) {
    fun source(source: CompanyDataSource): CompanySourceRecord? = sources.find { it.source == source.name }
}

/** 수집기(Python)가 출처마다 저장한 한 행. payload 는 원본 JSON */
data class CompanySourceRecord(
    val source: String,
    val status: String,
    val payload: String?,
    val reason: String?,
    val fetchedAt: LocalDateTime?,
)

/** 수집기의 SOURCE_* 값과 같음 */
enum class CompanyDataSource { WANTED, NPS, ESTIMATE, FSC, DART, VENTURE }
