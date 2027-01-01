package com.hirelog.api.company.domain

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
