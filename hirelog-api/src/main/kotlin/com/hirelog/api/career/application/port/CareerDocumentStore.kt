package com.hirelog.api.career.application.port

import com.hirelog.api.career.application.CareerKind
import java.time.LocalDateTime

data class CareerDocumentKey(
    val kind: CareerKind,
    val nameHash: String,
)

data class EncryptedCareerDocument(
    val key: CareerDocumentKey,
    val nameCipher: ByteArray,
    val contentCipher: ByteArray,
    val contentHash: String,
    val keyId: String,
)

data class SavedCareerDocument(
    val contentHash: String,
    val keyId: String,
)

interface CareerDocumentStore {
    /** 같은 회원의 목록 비교와 저장을 한 번에 하나씩. 트랜잭션 끝까지 유지 */
    fun lock(memberId: Long)

    fun findSaved(memberId: Long): Map<CareerDocumentKey, SavedCareerDocument>

    fun upsert(
        memberId: Long,
        documents: List<EncryptedCareerDocument>,
    )

    fun delete(
        memberId: Long,
        keys: Collection<CareerDocumentKey>,
    )

    fun markSynced(
        memberId: Long,
        syncedAt: LocalDateTime,
    )

    fun findSyncedAt(memberId: Long): LocalDateTime?

    fun existsSyncedBefore(time: LocalDateTime): Boolean
}
