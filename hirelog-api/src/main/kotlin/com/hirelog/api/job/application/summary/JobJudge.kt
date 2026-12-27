package com.hirelog.api.job.application.summary

import com.hirelog.api.company.application.view.CompanyBriefView
import com.hirelog.api.company.application.view.CompanyMetricType
import com.hirelog.api.job.application.summary.query.JobJudgement
import com.hirelog.api.job.application.summary.query.JudgedPosting
import com.hirelog.api.job.application.summary.query.JudgementBasis
import com.hirelog.api.job.domain.type.CompanyDomain
import com.hirelog.api.relation.application.jobpreference.JobPreference
import kotlin.math.roundToInt

/** 한 회원의 기준. 지금 회사를 고르지 않았으면 currentCompany 는 null */
class JobJudge(
    private val preference: JobPreference,
    private val careerYears: Int?,
    private val currentCompany: CompanyBriefView?,
) {
    companion object {
        private const val ONE_DECIMAL = 10.0
    }

    private val skills = preference.skills.map(String::lowercase).toSet()
    private val baseSalary = preference.baseSalary ?: currentCompany?.valueOf(CompanyMetricType.AVERAGE_SALARY)

    fun judge(
        item: JudgedPosting,
        company: CompanyBriefView?,
    ): JobJudgement {
        val other = company?.takeIf { it.id != currentCompany?.id }
        return JobJudgement(
            matchedSkills = item.techStackParsed.orEmpty().filter { it.lowercase() in skills },
            yearsGap = yearsGap(item),
            wantedDomain = wantedDomain(domainOf(item, company)),
            // 추정 연봉은 상한 때문에 낮게 나와 견주지 않음
            salaryDiff = other?.valueOf(CompanyMetricType.AVERAGE_SALARY)?.let { salary -> baseSalary?.let { salary - it } },
            employeesRatio = ratio(other, CompanyMetricType.EMPLOYEES),
            salesRatio = ratio(other, CompanyMetricType.SALES),
        )
    }

    fun basisOf(
        item: JudgedPosting,
        company: CompanyBriefView?,
    ) = JudgementBasis(
        domain = domainOf(item, company),
        baseSalary = baseSalary.takeUnless { currentCompany != null && company?.id == currentCompany.id },
    )

    private fun yearsGap(item: JudgedPosting): Int? {
        val min = item.minYears
        if (careerYears == null || min == null) return null
        val max = item.maxYears ?: Int.MAX_VALUE
        return careerYears - careerYears.coerceIn(min, max.coerceAtLeast(min))
    }

    /** 카드에 보이는 도메인과 같음. 회사에서 읽지 못하면 공고에 적힌 값. «기타» 는 분류하지 못했다는 뜻이라 모름 */
    private fun domainOf(
        item: JudgedPosting,
        company: CompanyBriefView?,
    ): CompanyDomain? =
        (company?.domain ?: CompanyDomain.entries.find { it.name == item.companyDomain })
            .takeUnless { it == CompanyDomain.OTHER }

    private fun wantedDomain(domain: CompanyDomain?): Boolean? =
        when (domain) {
            null -> null
            in preference.wantedDomains -> true
            in preference.avoidedDomains -> false
            else -> null
        }

    private fun ratio(
        company: CompanyBriefView?,
        type: CompanyMetricType,
    ): Double? {
        val mine = currentCompany?.valueOf(type)?.takeIf { it > 0 }
        val theirs = company?.valueOf(type)?.takeIf { it > 0 }
        return if (mine == null || theirs == null) null else (theirs.toDouble() / mine * ONE_DECIMAL).roundToInt() / ONE_DECIMAL
    }
}
