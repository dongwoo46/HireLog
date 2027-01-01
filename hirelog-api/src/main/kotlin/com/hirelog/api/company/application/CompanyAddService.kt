package com.hirelog.api.company.application

import com.hirelog.api.common.logging.log
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.port.CompanyProfileCommand
import com.hirelog.api.company.domain.ChosenWorkplace
import org.springframework.stereotype.Service

/** 목록에서 회사 추가. 출처의 값은 수집기가 다음 회차에 채움 */
@Service
class CompanyAddService(
    private val port: CompanyProfileCommand,
    private val query: CompanyInfoQuery,
    private val indexService: CompanyIndexService,
) {
    fun add(
        wantedAddress: String?,
        workplace: ChosenWorkplace?,
    ): AddedCompany {
        val wantedNumber = wantedAddress?.takeIf(String::isNotBlank)?.let(::wantedCompanyNumber)
        require(wantedNumber != null || workplace != null) { "원티드 주소나 국민연금 사업장 중 하나를 넣어 주세요." }
        workplace?.validate()
        val id = port.add(wantedNumber, workplace)
        // 원티드 주소만 받으면 모으기 전까지 보일 값 없음
        val visible = query.findByIds(listOf(id)).isNotEmpty()
        // 저장은 끝난 상태. 색인 실패분은 주기 갱신이 다시 넣음
        if (visible) {
            runCatching { indexService.sync(id) }
                .onFailure { log.error("[COMPANY_INDEX_SAVE_FAILED] companyId={}", id, it) }
        }
        return AddedCompany(id, visible)
    }
}

data class AddedCompany(
    val id: Long,
    val visible: Boolean,
)
