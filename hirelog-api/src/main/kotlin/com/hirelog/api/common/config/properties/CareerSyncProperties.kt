package com.hirelog.api.common.config.properties

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * 커리어 동기화의 쓰기 전용 키와 암호화 키
 *
 * 키가 비면 기능 꺼짐. 조합 검사는 AesCareerCipher
 */
@ConfigurationProperties(prefix = "hirelog.career-sync")
data class CareerSyncProperties(
    val memberId: Long? = null,
    val key: String? = null,
    val encryptionKey: String? = null,
) {
    // 설정 객체가 로그에 찍혀도 키가 나가지 않게
    override fun toString() = "CareerSyncProperties(memberId=$memberId)"
}
