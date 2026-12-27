package com.hirelog.api.relation.application.jobpreference.port

import com.hirelog.api.relation.application.jobpreference.JobPreference

interface JobPreferenceStore {
    fun find(memberId: Long): JobPreference?

    /** 적은 값 전체를 바꿈 */
    fun upsert(
        memberId: Long,
        preference: JobPreference,
    )

    /** 저장하거나 지원한 공고의 기술. 여러 공고에 나온 것부터 */
    fun findSkillsOfSavedPostings(
        memberId: Long,
        limit: Int,
    ): List<String>

    fun existsCompany(companyProfileId: Long): Boolean
}
