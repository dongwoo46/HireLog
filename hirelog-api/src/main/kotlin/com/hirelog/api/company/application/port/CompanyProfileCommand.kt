package com.hirelog.api.company.application.port

import com.hirelog.api.company.domain.ChosenWorkplace

interface CompanyProfileCommand {
    /** 둘 중 하나 이상 있어야 함. 이미 있는 회사면 그 번호 */
    fun add(
        wantedNumber: String?,
        workplace: ChosenWorkplace?,
    ): Long
}
