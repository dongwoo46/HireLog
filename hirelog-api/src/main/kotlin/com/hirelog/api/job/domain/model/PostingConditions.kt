package com.hirelog.api.job.domain.model

import jakarta.persistence.Column
import jakarta.persistence.Embeddable

/** 공고를 거르는 조건. 원본에 없으면 null */
@Embeddable
data class PostingConditions(
    @Column(name = "min_years")
    val minYears: Short? = null,
    /** 최소 연차가 있는데 비어 있으면 상한 없음 */
    @Column(name = "max_years")
    val maxYears: Short? = null,
    /** 예: 서울 서초구 */
    @Column(name = "location", length = MAX_LOCATION_LENGTH)
    val location: String? = null,
    @Column(name = "is_remote")
    val isRemote: Boolean? = null,
) {
    companion object {
        const val MAX_LOCATION_LENGTH = 100
    }
}
