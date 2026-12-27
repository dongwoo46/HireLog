package com.hirelog.api.relation.application.jobpreference.port

import com.hirelog.api.relation.application.jobpreference.JobPreference

interface JobPreferenceStore {
    fun find(memberId: Long): JobPreference?

    /** 적은 값 전체를 바꿈 */
    fun upsert(
        memberId: Long,
        preference: JobPreference,
    )

    fun existsCompany(companyProfileId: Long): Boolean
}
