package com.hirelog.api.job.application.summary

import com.hirelog.api.common.exception.EntityNotFoundException
import com.hirelog.api.company.application.CompanyComparisonReader
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.company.application.view.CompanySourceStatus
import com.hirelog.api.company.application.view.ComparedCompanyView
import com.hirelog.api.job.application.summary.port.JobSummaryQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchItem
import com.hirelog.api.job.application.summary.view.JobSummaryDetailView
import com.hirelog.api.job.domain.type.TechPractice
import com.hirelog.api.relation.application.jobpreference.CurrentCompanyService
import com.hirelog.api.relation.application.jobpreference.JobPreference
import com.hirelog.api.relation.application.jobpreference.JobPreferenceService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 공고의 낱말로 찾은 방식. have 는 지금 회사에서 하고 있다고 고른 것 */
data class ComparedPractice(
    val practice: TechPractice,
    val sentence: String,
    val have: Boolean,
)

/** 지금 회사와 공고를 낸 회사의 비교. 본인에게만 응답하고 로그에 남기지 않음 */
data class JobComparisonView(
    val mine: ComparedCompanyView?,
    val theirs: ComparedCompanyView?,
    /** 등록한 지금 회사를 아직 모으는 중 */
    val waiting: Boolean,
    /** 다 찾아봤지만 지금 회사의 값이 없음 */
    val notFound: Boolean,
    /** 직접 적은 비교할 연봉 */
    val baseSalary: Long?,
    val salaryDiff: Long?,
    val employeesRatio: Double?,
    val salesRatio: Double?,
    val newSkills: List<String>,
    val sharedSkills: List<String>,
    val practices: List<ComparedPractice>,
    val scaleSentences: List<String>,
)

@Service
@Transactional(readOnly = true)
class JobComparisonService(
    private val jobSummaryQuery: JobSummaryQuery,
    private val companyQuery: CompanyInfoQuery,
    private val preferenceService: JobPreferenceService,
    private val currentCompanyService: CurrentCompanyService,
    private val comparisonReader: CompanyComparisonReader,
) {
    fun compare(
        jobSummaryId: Long,
        memberId: Long,
    ): JobComparisonView {
        val posting =
            jobSummaryQuery.findDetailById(jobSummaryId, memberId) ?: throw EntityNotFoundException("JobSummary", jobSummaryId)
        val preference = preferenceService.get(memberId)
        val mine = preference.currentCompanyProfileId?.let(companyQuery::findById)?.let(comparisonReader::read)
        val theirs = posting.sourceUrl?.let(companyQuery::findByPostingUrl)?.let(comparisonReader::read)
        val current = currentCompanyService.get(memberId)
        // 고른 사업장은 프로필이 먼저 생겨, 값이 하나도 없는 동안도 모으는 중
        val statuses = current?.sources.orEmpty().map { it.status }
        val empty = current != null && CompanySourceStatus.FETCHED !in statuses
        val waiting = empty && statuses.any { it == CompanySourceStatus.PENDING || it == CompanySourceStatus.FAILED }
        return view(posting, preference, mine, theirs).copy(waiting = waiting, notFound = empty && !waiting)
    }

    /** 차이는 공고 카드와 같은 JobJudge 가 계산 */
    private fun view(
        posting: JobSummaryDetailView,
        preference: JobPreference,
        mine: ComparedCompanyView?,
        theirs: ComparedCompanyView?,
    ): JobComparisonView {
        val skills = skillsOf(posting)
        val judgement =
            JobJudge(preference, careerYears = null, currentCompany = mine?.toBrief())
                .judge(posting.toItem(skills), theirs?.toBrief())
        val shared = judgement.matchedSkills.toSet()
        val texts =
            listOfNotNull(posting.responsibilities, posting.requiredQualifications, posting.preferredQualifications)
        return JobComparisonView(
            mine = mine,
            theirs = theirs,
            waiting = false,
            notFound = false,
            baseSalary = preference.baseSalary,
            salaryDiff = judgement.salaryDiff,
            employeesRatio = judgement.employeesRatio,
            salesRatio = judgement.salesRatio,
            newSkills = skills.filterNot { it in shared },
            sharedSkills = skills.filter { it in shared },
            practices =
                PracticeFinder.find(texts).map {
                    ComparedPractice(it.practice, it.sentence, it.practice in preference.currentTechPractices)
                },
            // 이용자 수는 회사 소개에 적힌 공고가 많음
            scaleSentences = PracticeFinder.scaleSentences(texts + posting.summaryText),
        )
    }

    private fun skillsOf(posting: JobSummaryDetailView): List<String> =
        posting.techStack
            .orEmpty()
            .split(',', '\n')
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinctBy(String::lowercase)

    private fun ComparedCompanyView.toBrief() = CompanyBriefView(id, name, null, domain, metrics, salesGrowthPercent, employeeGrowth)

    private fun JobSummaryDetailView.toItem(skills: List<String>) =
        JobSummarySearchItem(
            id = summaryId,
            brandName = brandName,
            brandPositionName = brandPositionName,
            positionCategoryName = positionCategoryName,
            careerType = careerType.name,
            companyDomain = companyDomain,
            companySize = companySize,
            summaryText = summaryText,
            techStackParsed = skills,
            createdAt = createdAt,
        )
}
