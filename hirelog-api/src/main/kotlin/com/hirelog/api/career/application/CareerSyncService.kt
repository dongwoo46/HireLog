package com.hirelog.api.career.application

import com.hirelog.api.career.application.port.CareerCipher
import com.hirelog.api.career.application.port.CareerDocumentKey
import com.hirelog.api.career.application.port.CareerDocumentStore
import com.hirelog.api.career.application.port.EncryptedCareerDocument
import com.hirelog.api.common.exception.BusinessErrorCode
import com.hirelog.api.common.exception.BusinessException
import com.hirelog.api.common.logging.log
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest

@Service
class CareerSyncService(
    private val store: CareerDocumentStore,
    private val cipher: CareerCipher,
) {
    companion object {
        // 폴더를 잘못 읽은 목록이 서버 기록을 지우는 것 방지 (career-sync.md 7절)
        const val MAX_DELETE_PERCENT = 20
        private const val PERCENT = 100
    }

    /** 올려야 할 파일을 답하고 목록에 없는 것은 삭제 */
    @Transactional
    fun plan(
        memberId: Long,
        files: List<CareerFileHash>,
    ): CareerSyncPlan {
        val listed = files.associateBy { keyOf(it.kind, it.path) }
        require(listed.size == files.size) { "목록에 같은 파일이 두 번 있어요." }
        val saved = store.findContentHashes(memberId)
        val gone = saved.keys - listed.keys
        if (gone.size * PERCENT > saved.size * MAX_DELETE_PERCENT) {
            log.warn("[CAREER_SYNC_DELETE_REFUSED] memberId={}, saved={}, gone={}", memberId, saved.size, gone.size)
            throw BusinessException(BusinessErrorCode.CAREER_SYNC_DELETE_LIMIT)
        }
        store.delete(memberId, gone)
        val upload = listed.filter { (key, file) -> saved[key] != cipher.hash(file.sha256) }
        log.info("[CAREER_SYNC_PLANNED] memberId={}, upload={}, deleted={}", memberId, upload.size, gone.size)
        return CareerSyncPlan(upload.values.map { CareerFileRef(it.kind, it.path) }, gone.size)
    }

    @Transactional
    fun save(
        memberId: Long,
        files: List<CareerFile>,
    ) = store.upsert(memberId, files.map { encrypt(memberId, it) })

    private fun keyOf(
        kind: CareerKind,
        path: String,
    ) = CareerDocumentKey(kind, cipher.hash(path))

    private fun encrypt(
        memberId: Long,
        file: CareerFile,
    ): EncryptedCareerDocument {
        val key = keyOf(file.kind, file.path)
        // 다른 행의 암호문을 옮겨 붙이면 복호화가 실패하도록 행 위치를 묶음
        val context = "$memberId|${key.kind}|${key.nameHash}"
        val sha256 = MessageDigest.getInstance("SHA-256").digest(file.content.toByteArray())
        return EncryptedCareerDocument(
            key = key,
            nameCipher = cipher.encrypt(file.path, context),
            contentCipher = cipher.encrypt(file.content, context),
            contentHash = cipher.hash(sha256.joinToString("") { "%02x".format(it) }),
        )
    }
}
