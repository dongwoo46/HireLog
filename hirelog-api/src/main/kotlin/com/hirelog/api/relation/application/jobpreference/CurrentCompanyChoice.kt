package com.hirelog.api.relation.application.jobpreference

import java.security.MessageDigest

/** 국민연금에서 고른 사업장. 수집기가 이 값을 원티드 대신 대조 기준으로 씀 */
data class ChosenWorkplace(
    val name: String,
    /** 공개되는 앞 6자리 */
    val businessNo: String,
    val address: String,
) {
    /** 이름과 주소까지 넣어, 한 회원이 적은 값이 다른 사업장을 고른 회원에게 섞이지 않게 함 */
    fun key(): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$name|$address".toByteArray())
        return "$businessNo-" + digest.joinToString("") { "%02x".format(it) }.take(KEY_HASH_LENGTH)
    }

    fun validate() {
        require(name.isNotBlank() && name.length <= MAX_NAME_LENGTH) { "사업장 이름을 확인해 주세요." }
        require(BUSINESS_NO.matches(businessNo)) { "사업자번호 앞 6자리를 확인해 주세요." }
        require(address.length <= MAX_ADDRESS_LENGTH) { "사업장 주소가 너무 길어요." }
    }

    companion object {
        // company_profile.name 의 길이
        private const val MAX_NAME_LENGTH = 200
        private const val MAX_ADDRESS_LENGTH = 300
        private const val KEY_HASH_LENGTH = 16
        private val BUSINESS_NO = Regex("\\d{6}")
    }
}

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

        // 주소를 열지 않고 번호만 꺼냄. 앞에 다른 주소가 붙은 값은 받지 않음
        private val WANTED_COMPANY = Regex("(?:(?:https?://)?(?:www\\.)?wanted\\.co\\.kr/company/)?([1-9]\\d{0,17})/?(?:[?#].*)?")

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
                externalId = wantedAddress?.let(::companyNumberOf) ?: workplace?.key(),
                formerName = formerName?.trim()?.ifEmpty { null },
                workplace = workplace,
            )
        }

        private fun companyNumberOf(address: String): String =
            requireNotNull(WANTED_COMPANY.matchEntire(address.trim())) { "원티드 회사 주소(wanted.co.kr/company/번호)를 붙여 주세요." }
                .groupValues[1]
    }
}
