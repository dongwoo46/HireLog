package com.hirelog.api.career.infra.crypto

import com.hirelog.api.career.application.port.CareerCipher
import com.hirelog.api.common.config.properties.CareerSyncProperties
import org.springframework.stereotype.Component
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** AES-256-GCM. 결과는 nonce 12바이트 + 암호문 + 태그 */
@Component
class AesCareerCipher(
    private val properties: CareerSyncProperties,
) : CareerCipher {
    companion object {
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
        private const val HMAC = "HmacSHA256"
        private const val KEY_BYTES = 32
        private const val KEY_ID_LENGTH = 16
    }

    // 설정 검사를 바인딩 밖에서 함. 바인딩 실패 보고는 속성 값을 로그에 찍음
    init {
        check(properties.key.isNullOrBlank() || properties.memberId != null) { "커리어 동기화 키에 member-id 필요" }
        check(properties.key.isNullOrBlank() || properties.key.length >= KEY_BYTES) { "커리어 동기화 키는 32자 이상" }
        check(properties.key.isNullOrBlank() || masterKeyOrNull != null) { "커리어 동기화 키에 encryption-key 필요" }
        check(masterKeyOrNull.let { it == null || it.size == KEY_BYTES }) { "암호화 키는 base64 32바이트" }
    }

    private val random = SecureRandom()

    override val keyId: String
        get() = hmac(masterKey(), "key-id").toHex().take(KEY_ID_LENGTH)

    override fun hash(value: String): String = hmac(hmac(masterKey(), "hash"), value).toHex()

    override fun encrypt(
        value: String,
        context: String,
    ): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(hmac(masterKey(), "encrypt"), "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(context.toByteArray())
        return nonce + cipher.doFinal(value.toByteArray())
    }

    private val masterKeyOrNull: ByteArray?
        get() = properties.encryptionKey?.takeIf { it.isNotBlank() }?.let { Base64.getDecoder().decode(it) }

    private fun masterKey(): ByteArray = checkNotNull(masterKeyOrNull) { "커리어 암호화 키 없음" }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun hmac(
        key: ByteArray,
        value: String,
    ): ByteArray = Mac.getInstance(HMAC).apply { init(SecretKeySpec(key, HMAC)) }.doFinal(value.toByteArray())
}
