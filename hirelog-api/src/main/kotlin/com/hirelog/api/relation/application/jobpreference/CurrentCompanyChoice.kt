package com.hirelog.api.relation.application.jobpreference

import com.hirelog.api.company.application.wantedCompanyNumber
import com.hirelog.api.company.domain.ChosenWorkplace

/** 지금 회사로 고른 값. 이미 모은 회사, 원티드 회사 번호, 국민연금 사업장 중 하나만 있음 */
data class CurrentCompanyChoice(
    val companyProfileId: Long?,
    /** 원티드 회사 번호, 또는 workplace 로 만든 번호 */
    val externalId: String?,
    /** 이름이 바뀐 회사만 */
    val formerName: String?,
    val workplace: ChosenWorkplace? = null,
) {
    init {
        require((companyProfileId == null) != (externalId == null)) { ONE_OF }
        require(formerName == null || formerName.length <= MAX_NAME_LENGTH) { "옛 이름은 ${MAX_NAME_LENGTH}자까지 적을 수 있어요." }
    }

    companion object {
        const val MAX_NAME_LENGTH = 100
        private const val ONE_OF = "모은 회사, 원티드 주소, 국민연금 사업장 중 하나만 보내 주세요."

        fun of(
            companyProfileId: Long?,
            wantedAddress: String?,
            formerName: String?,
            workplace: ChosenWorkplace? = null,
        ): CurrentCompanyChoice {
            require(listOfNotNull(companyProfileId, wantedAddress, workplace).size == 1) { ONE_OF }
            workplace?.validate()
            return CurrentCompanyChoice(
                companyProfileId = companyProfileId,
                externalId = wantedAddress?.let(::wantedCompanyNumber) ?: workplace?.key(),
                formerName = formerName?.trim()?.ifEmpty { null },
                workplace = workplace,
            )
        }
    }
}
