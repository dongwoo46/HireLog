package com.hirelog.api.career.infra.crypto

import com.hirelog.api.career.application.port.CareerCipher
import com.hirelog.api.common.config.properties.CareerSyncProperties
import org.springframework.stereotype.Component
import java.security.SecureRandom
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
    }

    private val random = SecureRandom()

    override fun hash(value: String): String = hmac(masterKey(), "hash:$value").joinToString("") { "%02x".format(it) }

    override fun encrypt(
        value: String,
        context: String,
    ): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(masterKey(), "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(context.toByteArray())
        return nonce + cipher.doFinal(value.toByteArray())
    }

    private fun masterKey(): ByteArray = checkNotNull(properties.encryptionKeyBytes) { "커리어 암호화 키 없음" }

    private fun hmac(
        key: ByteArray,
        value: String,
    ): ByteArray = Mac.getInstance(HMAC).apply { init(SecretKeySpec(key, HMAC)) }.doFinal(value.toByteArray())
}
