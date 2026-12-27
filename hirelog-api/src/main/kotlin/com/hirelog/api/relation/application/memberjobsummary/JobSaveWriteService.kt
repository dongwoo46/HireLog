package com.hirelog.api.relation.application.memberjobsummary

import com.hirelog.api.common.exception.EntityNotFoundException
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.relation.application.companyinterest.port.CompanyInterestCommand
import com.hirelog.api.relation.application.companyinterest.port.CompanyInterestQuery
import com.hirelog.api.relation.application.memberjobsummary.port.MemberJobSummaryQuery
import com.hirelog.api.relation.domain.type.CompanyInterestLevel
import com.hirelog.api.relation.domain.type.MemberJobSummarySaveType
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 공고 저장과 회사 관심 단계는 같은 값이라 함께 커밋 */
@Service
@Transactional
class JobSaveWriteService(
    private val command: MemberJobSummaryCommand,
    private val query: MemberJobSummaryQuery,
    private val companyQuery: CompanyInfoQuery,
    private val interestCommand: CompanyInterestCommand,
    private val interestQuery: CompanyInterestQuery,
) {
    /** «제외» 는 저장 목록에서 빠짐. 지원한 공고는 지원 상태를 두고 단계만 바꿈 */
    fun save(
        memberId: Long,
        jobSummaryId: Long,
        level: CompanyInterestLevel,
    ) {
        val companyId = lockCompany(memberId, jobSummaryId)
        command.insertUnsavedIfAbsent(memberId, jobSummaryId)
        val summary =
            command.findEntityForUpdate(memberId, jobSummaryId)
                ?: throw EntityNotFoundException("JobSummary", jobSummaryId)
        companyId ?: throw EntityNotFoundException("CompanyProfile", "jobSummaryId=$jobSummaryId")
        val isExcluded = level == CompanyInterestLevel.EXCLUDED
        when (summary.saveType) {
            MemberJobSummarySaveType.UNSAVED -> if (!isExcluded) summary.restoreFromArchived()
            MemberJobSummarySaveType.SAVED -> if (isExcluded) summary.changeStatus(MemberJobSummarySaveType.UNSAVED)
            MemberJobSummarySaveType.APPLY -> Unit
        }
        command.save(summary)
        interestCommand.upsert(memberId, companyId, level)
    }

    /** 회사의 단계만 지움. 제외를 풀 때 씀 */
    fun clearLevel(
        memberId: Long,
        jobSummaryId: Long,
    ) {
        lockCompany(memberId, jobSummaryId)?.let { interestCommand.delete(memberId, it) }
    }

    /** @return 회사에 남은 단계. 제외한 회사이거나 같은 회사의 다른 공고를 저장해 두었으면 지우지 않음 */
    fun unsave(
        memberId: Long,
        jobSummaryId: Long,
    ): CompanyInterestLevel? {
        val companyId = lockCompany(memberId, jobSummaryId)
        command.findEntityForUpdate(memberId, jobSummaryId)?.let { summary ->
            summary.changeStatus(MemberJobSummarySaveType.UNSAVED)
            command.save(summary)
        }
        companyId ?: return null
        val level = interestQuery.findLevels(memberId)[companyId]
        val isKept = level == CompanyInterestLevel.EXCLUDED || hasSavedPosting(memberId, companyId)
        if (!isKept) interestCommand.delete(memberId, companyId)
        return level.takeIf { isKept }
    }

    /** 같은 회사의 다른 공고를 함께 바꾸는 요청이 서로의 커밋 전 상태로 판단하지 않게, 공고 행보다 먼저 잠금 */
    private fun lockCompany(
        memberId: Long,
        jobSummaryId: Long,
    ): Long? =
        companyQuery.findByPostingIds(setOf(jobSummaryId))[jobSummaryId]?.id?.also {
            interestCommand.lock(memberId, it)
        }

    private fun hasSavedPosting(
        memberId: Long,
        companyId: Long,
    ): Boolean {
        val postingIds = companyQuery.findPostingIds(setOf(companyId)).toSet()
        return query
            .findSavedStatesByJobSummaryIds(memberId, postingIds)
            .values
            .any { it.saveType != MemberJobSummarySaveType.UNSAVED }
    }
}
