package com.hirelog.api.company.presentation.controller.dto

import com.hirelog.api.company.domain.ChosenWorkplace

/** 원티드 주소와 국민연금 사업장 중 하나 이상 */
data class CompanyAddReq(
    val wantedAddress: String? = null,
    val workplace: ChosenWorkplace? = null,
)
