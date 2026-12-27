package com.hirelog.api.relation.application.jobpreference

import com.hirelog.api.job.domain.type.CompanyDomain
import com.hirelog.api.job.domain.type.TechPractice

/** 공고를 비교할 내 기준. 적지 않은 값은 비어 있음 */
data class JobPreference(
    val skills: List<String> = emptyList(),
    val wantedDomains: Set<CompanyDomain> = emptySet(),
    val avoidedDomains: Set<CompanyDomain> = emptySet(),
    /** 읽기만 함. 바꾸기는 CurrentCompanyService. 등록한 회사는 모은 뒤부터 있음 */
    val currentCompanyProfileId: Long? = null,
    /** 비교할 연봉(원) */
    val baseSalary: Long? = null,
    /** 지금 회사에서 하고 있는 것 */
    val currentTechPractices: Set<TechPractice> = emptySet(),
) {
    init {
        require(skills.size <= MAX_SKILLS) { "skills must be at most $MAX_SKILLS" }
        require(skills.all { it.isNotBlank() && it.length <= MAX_SKILL_LENGTH }) { "skill must be 1 to $MAX_SKILL_LENGTH characters" }
        require(wantedDomains.none { it in avoidedDomains }) { "a domain cannot be both wanted and avoided" }
        require(baseSalary == null || baseSalary > 0) { "baseSalary must be positive" }
    }

    companion object {
        const val MAX_SKILLS = 100
        const val MAX_SKILL_LENGTH = 50
    }
}
