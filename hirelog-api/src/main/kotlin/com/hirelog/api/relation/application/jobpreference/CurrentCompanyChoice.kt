package com.hirelog.api.relation.application.jobpreference

/** 지금 회사로 고른 값. 이미 모은 회사와 새로 등록할 원티드 회사 번호 중 하나만 있음 */
data class CurrentCompanyChoice(
    val companyProfileId: Long?,
    val externalId: String?,
    /** 이름이 바뀐 회사만 */
    val formerName: String?,
) {
    init {
        require((companyProfileId == null) != (externalId == null)) { "모은 회사와 원티드 주소 중 하나만 보내 주세요." }
        require(formerName == null || formerName.length <= MAX_NAME_LENGTH) { "옛 이름은 ${MAX_NAME_LENGTH}자까지 적을 수 있어요." }
    }

    companion object {
        const val MAX_NAME_LENGTH = 100

        // 주소를 열지 않고 번호만 꺼냄. 앞에 다른 주소가 붙은 값은 받지 않음
        private val WANTED_COMPANY = Regex("(?:(?:https?://)?(?:www\\.)?wanted\\.co\\.kr/company/)?([1-9]\\d{0,17})/?(?:[?#].*)?")

        fun of(
            companyProfileId: Long?,
            wantedAddress: String?,
            formerName: String?,
        ) = CurrentCompanyChoice(
            companyProfileId = companyProfileId,
            externalId = wantedAddress?.let(::companyNumberOf),
            formerName = formerName?.trim()?.ifEmpty { null },
        )

        private fun companyNumberOf(address: String): String =
            requireNotNull(WANTED_COMPANY.matchEntire(address.trim())) { "원티드 회사 주소(wanted.co.kr/company/번호)를 붙여 주세요." }
                .groupValues[1]
    }
}
