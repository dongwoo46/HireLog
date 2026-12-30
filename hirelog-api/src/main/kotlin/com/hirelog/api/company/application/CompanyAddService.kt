package com.hirelog.api.company.application

import com.hirelog.api.common.logging.log
import com.hirelog.api.company.application.port.CompanyAddPort
import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.domain.ChosenWorkplace
import org.springframework.stereotype.Service

/** 목록에서 회사 추가. 출처의 값은 수집기가 다음 회차에 채움 */
@Service
class CompanyAddService(
    private val port: CompanyAddPort,
    private val query: CompanyInfoQuery,
    private val indexService: CompanyIndexService,
) {
    fun add(
        wantedAddress: String,
        workplace: ChosenWorkplace,
    ): Long {
        val externalId = wantedCompanyNumber(wantedAddress)
        workplace.validate()
        val id = port.add(externalId, workplace)
        require(query.findByIds(listOf(id)).isNotEmpty()) { "원티드에서 사라진 회사예요. 주소를 확인해 주세요." }
        // 저장은 끝난 상태. 색인 실패분은 주기 갱신이 다시 넣음
        runCatching { indexService.sync(id) }
            .onFailure { log.error("[COMPANY_INDEX_SAVE_FAILED] companyId={}", id, it) }
        return id
    }
}
