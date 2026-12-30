package com.hirelog.api.career.application

import com.hirelog.api.career.application.port.CareerCipher
import com.hirelog.api.career.application.port.CareerDocumentKey
import com.hirelog.api.career.application.port.CareerDocumentStore
import com.hirelog.api.career.application.port.EncryptedCareerDocument
import com.hirelog.api.common.exception.BusinessErrorCode
import com.hirelog.api.common.exception.BusinessException
import com.hirelog.api.common.logging.log
import com.hirelog.api.common.utils.Hasher
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime

@Service
class CareerSyncService(
    private val store: CareerDocumentStore,
    private val cipher: CareerCipher,
) {
    companion object {
        // 폴더를 잘못 읽은 목록이 서버 기록을 지우는 것 방지 (career-sync.md 7절)
        const val MAX_DELETE_PERCENT = 20
        private const val PERCENT = 100

        // career-sync.md 7절
        const val MAX_SILENT_DAYS = 7L
    }

    /** 올려야 할 파일을 답하고 목록에 없는 것은 삭제 */
    @Transactional
    fun plan(
        memberId: Long,
        files: List<CareerFileHash>,
    ): CareerSyncPlan {
        val listed = files.associateBy { keyOf(it.kind, it.path) }
        require(listed.size == files.size) { "목록에 같은 파일이 두 번 있어요." }
        store.lock(memberId)
        // 옛 키 행은 되읽을 수 없어 삭제 비율 계산에서 뺌
        val (current, stale) = store.findSaved(memberId).entries.partition { it.value.keyId == cipher.keyId }
        val saved = current.associate { it.key to it.value.contentHash }
        val gone = saved.keys - listed.keys
        requireDeletable(saved.size, gone.size)
        val deleted = gone + stale.map { it.key }
        store.delete(memberId, deleted)
        val upload = listed.filter { (key, file) -> saved[key] != cipher.hash(file.sha256) }
        // 올리다 실패한 날을 성공으로 남기지 않게 남은 것이 없을 때만
        if (upload.isEmpty()) store.markSynced(memberId, LocalDateTime.now())
        log.info("[CAREER_SYNC_PLANNED] memberId={}, upload={}, deleted={}", memberId, upload.size, deleted.size)
        return CareerSyncPlan(upload.values.map { CareerFileRef(it.kind, it.path) }, deleted.size)
    }

    @Transactional
    fun save(
        memberId: Long,
        files: List<CareerFile>,
    ) {
        store.lock(memberId)
        store.upsert(memberId, files.map { encrypt(memberId, it) })
    }

    @Transactional(readOnly = true)
    fun findSyncedAt(memberId: Long): LocalDateTime? = store.findSyncedAt(memberId)

    /** 한 번이라도 동기화한 뒤 멈춘 경우만. 설정하지 않은 상태는 제외 */
    @Transactional(readOnly = true)
    fun isStalled(): Boolean = store.existsSyncedBefore(LocalDateTime.now().minusDays(MAX_SILENT_DAYS))

    private fun requireDeletable(
        saved: Int,
        gone: Int,
    ) {
        if (gone * PERCENT > saved * MAX_DELETE_PERCENT) {
            throw BusinessException(
                BusinessErrorCode.CAREER_SYNC_DELETE_LIMIT,
                "한 번에 $MAX_DELETE_PERCENT%를 넘게 지우는 목록이라 거절했어요. (저장 $saved, 삭제 $gone)",
            )
        }
    }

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
        return EncryptedCareerDocument(
            key = key,
            nameCipher = cipher.encrypt(file.path, "$context|name"),
            contentCipher = cipher.encrypt(file.content, "$context|content"),
            contentHash = cipher.hash(Hasher.hash(file.content)),
            keyId = cipher.keyId,
        )
    }
}
