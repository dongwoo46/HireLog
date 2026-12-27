package com.hirelog.api.recommend.application.profile.port

import com.hirelog.api.recommend.application.profile.CareerProfileStatusView
import com.hirelog.api.recommend.domain.CareerProfile

interface CareerProfileStore {
    fun findStatus(memberId: Long): CareerProfileStatusView?

    /** 이전 값을 통째로 바꿈 */
    fun replace(
        memberId: Long,
        profile: CareerProfile,
    )
}
