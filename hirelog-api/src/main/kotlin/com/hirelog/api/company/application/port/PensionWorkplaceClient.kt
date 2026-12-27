package com.hirelog.api.company.application.port

/** 국민연금 가입 사업장 조회. 실패하면 예외 */
interface PensionWorkplaceClient {
    /** 이름에 name 이 들어간 사업장의 달마다 줄. 너무 많아 다 읽지 않으면 null */
    fun find(name: String): List<PensionWorkplaceRow>?
}

data class PensionWorkplaceRow(
    /** 예: 202611 */
    val month: String,
    val name: String,
    /** 공개되는 앞 6자리 */
    val businessNo: String,
    val address: String,
    val joined: Boolean,
)
