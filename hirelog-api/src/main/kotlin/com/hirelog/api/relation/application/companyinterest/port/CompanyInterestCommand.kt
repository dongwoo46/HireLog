package com.hirelog.api.relation.application.companyinterest.port

import com.hirelog.api.relation.domain.type.CompanyInterestLevel

interface CompanyInterestCommand {
    /** 이 회원이 이 회사의 공고와 단계를 바꾸는 요청을 커밋할 때까지 줄 세움 */
    fun lock(
        memberId: Long,
        companyProfileId: Long,
    )

    /** @return 회사가 없으면 false */
    fun upsert(
        memberId: Long,
        companyProfileId: Long,
        level: CompanyInterestLevel,
    ): Boolean

    fun delete(
        memberId: Long,
        companyProfileId: Long,
    )
}
