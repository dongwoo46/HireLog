package com.hirelog.api.job.application.summary

import com.hirelog.api.brand.domain.Brand
import com.hirelog.api.position.domain.Position

/** 공고가 어느 회사의 어느 직무인지 */
data class JobSummaryTarget(
    val brand: Brand,
    val position: Position,
    val brandPositionId: Long,
    // 공고 제목. BrandPosition.displayName 은 같은 직무 첫 공고의 제목이라 쓰지 않음
    val title: String,
)
