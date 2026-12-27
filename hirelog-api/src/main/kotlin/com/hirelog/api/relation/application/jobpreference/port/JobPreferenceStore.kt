package com.hirelog.api.relation.application.jobpreference.port

import com.hirelog.api.relation.application.jobpreference.ChosenWorkplace
import com.hirelog.api.relation.application.jobpreference.CurrentCompanyChoice
import com.hirelog.api.relation.application.jobpreference.JobPreference

interface JobPreferenceStore {
    fun find(memberId: Long): JobPreference?

    /** 지금 회사를 뺀 나머지 값 전체를 바꿈 */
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

    fun findCurrentCompany(memberId: Long): CurrentCompanyRecord?

    fun saveCurrentCompany(
        memberId: Long,
        choice: CurrentCompanyChoice,
    )

    fun clearCurrentCompany(memberId: Long)
}

/** 등록한 회사는 수집기가 company_profile 을 만든 뒤부터 companyProfileId 가 있음 */
data class CurrentCompanyRecord(
    val companyProfileId: Long?,
    val externalId: String?,
    val formerName: String?,
    /** 원티드 수집 상태. 아직 읽지 않았으면 null */
    val wantedStatus: String?,
    /** 국민연금에서 골라 등록한 회사만 */
    val workplace: ChosenWorkplace? = null,
)
