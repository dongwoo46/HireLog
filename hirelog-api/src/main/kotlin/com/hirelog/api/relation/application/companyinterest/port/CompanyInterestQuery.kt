package com.hirelog.api.relation.application.companyinterest.port

import com.hirelog.api.relation.domain.type.CompanyInterestLevel

interface CompanyInterestQuery {
    /** 이 회원이 관심 단계를 매긴 회사 번호 전부 */
    fun findLevels(memberId: Long): Map<Long, CompanyInterestLevel>
}
