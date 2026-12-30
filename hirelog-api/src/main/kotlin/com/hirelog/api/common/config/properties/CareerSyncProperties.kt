package com.hirelog.api.common.config.properties

import org.springframework.boot.context.properties.ConfigurationProperties
import java.util.Base64

/**
 * 커리어 동기화의 쓰기 전용 키와 암호화 키
 *
 * 키가 비면 기능 꺼짐. 키만 있고 계정이나 암호화 키가 없으면 기동 실패
 */
@ConfigurationProperties(prefix = "hirelog.career-sync")
data class CareerSyncProperties(
    val memberId: Long? = null,
    val key: String? = null,
    val encryptionKey: String? = null,
) {
    companion object {
        private const val KEY_BYTES = 32
    }

    val encryptionKeyBytes: ByteArray? =
        encryptionKey?.takeIf { it.isNotBlank() }?.let { Base64.getDecoder().decode(it) }

    init {
        require(encryptionKeyBytes == null || encryptionKeyBytes.size == KEY_BYTES) { "암호화 키는 base64 32바이트" }
        require(key.isNullOrBlank() || (memberId != null && encryptionKeyBytes != null)) {
            "커리어 동기화 키에는 member-id 와 encryption-key 필요"
        }
    }

    // 설정 객체가 로그에 찍혀도 키가 나가지 않게
    override fun toString() = "CareerSyncProperties(memberId=$memberId)"
}
