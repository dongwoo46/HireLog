package com.hirelog.api.company.presentation.controller.dto

import com.hirelog.api.company.domain.ChosenWorkplace

/** 국민연금 검색에서 고른 사업장과 그 회사의 원티드 주소 */
data class CompanyAddReq(
    val wantedAddress: String,
    val workplace: ChosenWorkplace,
)

data class CompanyAddedRes(
    val id: Long,
)
