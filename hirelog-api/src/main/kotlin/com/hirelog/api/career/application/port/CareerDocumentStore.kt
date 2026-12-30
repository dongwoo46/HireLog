package com.hirelog.api.career.application.port

import com.hirelog.api.career.application.CareerKind

data class CareerDocumentKey(
    val kind: CareerKind,
    val nameHash: String,
)

data class EncryptedCareerDocument(
    val key: CareerDocumentKey,
    val nameCipher: ByteArray,
    val contentCipher: ByteArray,
    val contentHash: String,
)

interface CareerDocumentStore {
    fun findContentHashes(memberId: Long): Map<CareerDocumentKey, String>

    fun upsert(
        memberId: Long,
        documents: List<EncryptedCareerDocument>,
    )

    fun delete(
        memberId: Long,
        keys: Collection<CareerDocumentKey>,
    )
}
