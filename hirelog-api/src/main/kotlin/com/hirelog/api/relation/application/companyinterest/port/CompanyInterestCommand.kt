package com.hirelog.api.relation.application.companyinterest.port

import com.hirelog.api.relation.domain.type.CompanyInterestLevel

interface CompanyInterestCommand {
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
