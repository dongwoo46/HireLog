package com.hirelog.api.relation.application.jobpreference

import com.hirelog.api.common.exception.EntityNotFoundException
import com.hirelog.api.company.application.CompanyDetailReader
import com.hirelog.api.company.application.port.CompanyDataSource
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.view.CompanyNoMatchReason
import com.hirelog.api.company.application.view.CompanyProfileDetailView
import com.hirelog.api.company.application.view.CompanySourceStatus
import com.hirelog.api.company.application.view.CompanySourceView
import com.hirelog.api.relation.application.jobpreference.port.JobPreferenceStore
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** 지금 회사와 출처마다 모은 상태. 본인에게만 응답하고 로그에 남기지 않음 */
data class CurrentCompanyView(
    /** 원티드 정보까지 모은 회사만 */
    val companyProfileId: Long?,
    /** 직접 등록한 원티드 회사 번호 */
    val externalId: String?,
    val name: String?,
    val formerName: String?,
    val sources: List<CurrentCompanySourceView>,
)

data class CurrentCompanySourceView(
    val source: CompanyDataSource,
    val status: CompanySourceStatus,
    val reason: CompanyNoMatchReason? = null,
)

/** 지금 회사 고르기와 등록. 회사 자료는 수집기가 만들고 여기서는 번호만 남김 */
@Service
class CurrentCompanyService(
    private val store: JobPreferenceStore,
    private val companyQuery: CompanyInfoQuery,
    private val detailReader: CompanyDetailReader,
) {
    companion object {
        private val GOV_SOURCES =
            listOf(CompanyDataSource.NPS, CompanyDataSource.FSC, CompanyDataSource.DART, CompanyDataSource.VENTURE)
        private const val GONE = "GONE"
    }

    @Transactional(readOnly = true)
    fun get(memberId: Long): CurrentCompanyView? {
        val current = store.findCurrentCompany(memberId) ?: return null
        val detail = current.companyProfileId?.let(companyQuery::findById)?.let(detailReader::read)
        return CurrentCompanyView(
            companyProfileId = detail?.id,
            externalId = current.externalId,
            name = detail?.name,
            formerName = current.formerName,
            sources = if (detail == null) waitingSources(current.wantedStatus) else sourcesOf(detail),
        )
    }

    @Transactional
    fun change(
        memberId: Long,
        choice: CurrentCompanyChoice,
    ) {
        choice.companyProfileId?.let {
            if (!store.existsCompany(it)) throw EntityNotFoundException("CompanyProfile", it)
        }
        store.saveCurrentCompany(memberId, choice)
    }

    @Transactional
    fun clear(memberId: Long) = store.clearCurrentCompany(memberId)

    /** 나머지 출처는 원티드의 주소로 같은 회사인지 가려, 원티드를 모아야 찾기 시작함 */
    private fun waitingSources(wantedStatus: String?): List<CurrentCompanySourceView> {
        val wanted =
            when (wantedStatus) {
                null -> CompanySourceStatus.PENDING
                GONE -> CompanySourceStatus.NO_MATCH
                else -> CompanySourceStatus.FAILED
            }
        return listOf(CurrentCompanySourceView(CompanyDataSource.WANTED, wanted)) +
            GOV_SOURCES.map { CurrentCompanySourceView(it, CompanySourceStatus.PENDING) }
    }

    private fun sourcesOf(detail: CompanyProfileDetailView): List<CurrentCompanySourceView> =
        listOf(
            CurrentCompanySourceView(CompanyDataSource.WANTED, CompanySourceStatus.FETCHED),
            detail.pension.toSource(CompanyDataSource.NPS),
            detail.corporation.toSource(CompanyDataSource.FSC),
            detail.disclosure.toSource(CompanyDataSource.DART),
            detail.venture.toSource(CompanyDataSource.VENTURE),
        )

    private fun CompanySourceView<*>.toSource(source: CompanyDataSource) = CurrentCompanySourceView(source, status, reason)
}
