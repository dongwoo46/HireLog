package com.hirelog.api.company.application.port

import com.hirelog.api.company.domain.ChosenWorkplace

interface CompanyAddPort {
    /** 원티드 회사 번호의 프로필과 대조 기준 사업장. 이미 있으면 기존 값 유지하고 그 번호 */
    fun add(
        externalId: String,
        workplace: ChosenWorkplace,
    ): Long
}
