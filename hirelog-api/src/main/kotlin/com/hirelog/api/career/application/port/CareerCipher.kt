package com.hirelog.api.career.application.port

interface CareerCipher {
    /** 평문을 되찾을 수 없는 키 해시. 파일 찾기와 변경 판별용 */
    fun hash(value: String): String

    fun encrypt(
        value: String,
        context: String,
    ): ByteArray
}
