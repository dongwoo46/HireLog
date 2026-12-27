package com.hirelog.api.relation.application.jobpreference

import com.hirelog.api.common.exception.EntityNotFoundException
import com.hirelog.api.relation.application.jobpreference.port.JobPreferenceStore
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class JobPreferenceService(
    private val store: JobPreferenceStore,
) {
    companion object {
        private const val MAX_SKILL_CANDIDATES = 30
    }

    @Transactional(readOnly = true)
    fun findSkillCandidates(memberId: Long): List<String> = store.findSkillsOfSavedPostings(memberId, MAX_SKILL_CANDIDATES)

    @Transactional(readOnly = true)
    fun get(memberId: Long): JobPreference = store.find(memberId) ?: JobPreference()

    @Transactional
    fun save(
        memberId: Long,
        preference: JobPreference,
    ) {
        preference.currentCompanyProfileId?.let {
            if (!store.existsCompany(it)) throw EntityNotFoundException("CompanyProfile", it)
        }
        store.upsert(memberId, preference.copy(skills = preference.skills.map(String::trim).distinctBy(String::lowercase)))
    }
}
