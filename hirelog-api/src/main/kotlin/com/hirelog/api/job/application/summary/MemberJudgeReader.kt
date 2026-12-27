package com.hirelog.api.job.application.summary

import com.hirelog.api.common.logging.log
import com.hirelog.api.company.application.CompanyBriefReader
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.member.application.port.MemberQuery
import com.hirelog.api.relation.application.jobpreference.JobPreferenceService
import org.springframework.stereotype.Component

/** 회원의 기준을 읽음. 공고 카드와 추천 계산이 함께 써서 두 값이 어긋나지 않음 */
@Component
class MemberJudgeReader(
    private val preferenceService: JobPreferenceService,
    private val memberQuery: MemberQuery,
    private val companyQuery: CompanyInfoQuery,
    private val briefReader: CompanyBriefReader,
) {
    fun read(memberId: Long): JobJudge {
        val preference = preferenceService.get(memberId)
        return JobJudge(
            preference = preference,
            careerYears = memberQuery.findDetailById(memberId)?.careerYears,
            currentCompany = preference.currentCompanyProfileId?.let(::readCompany),
        )
    }

    // 지금 회사의 원본이 깨져도 기술과 연차는 견줄 수 있음
    private fun readCompany(id: Long): CompanyBriefView? =
        runCatching { companyQuery.findById(id)?.let(briefReader::read) }
            .onFailure { log.error("[CURRENT_COMPANY_FAILED] companyId={}", id, it) }
            .getOrNull()
}
