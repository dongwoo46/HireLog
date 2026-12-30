package com.hirelog.api.career.infra.persistence.jdbc

import com.hirelog.api.career.application.CareerKind
import com.hirelog.api.career.application.port.CareerDocumentKey
import com.hirelog.api.career.application.port.CareerDocumentStore
import com.hirelog.api.career.application.port.EncryptedCareerDocument
import com.hirelog.api.career.application.port.SavedCareerDocument
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Component
import java.time.LocalDateTime

@Component
class CareerDocumentJdbcStore(
    private val jdbcTemplate: JdbcTemplate,
) : CareerDocumentStore {
    companion object {
        private const val FIND_SQL = "SELECT kind, name_hash, content_hash, key_id FROM career_document WHERE member_id = ?"
        private const val LOCK_SQL =
            "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended('career_document:' || ?, 0))) locked"
        private const val DELETE_SQL = "DELETE FROM career_document WHERE member_id = ? AND kind = ? AND name_hash = ?"
        private const val UPSERT_SQL = """
            INSERT INTO career_document
                (member_id, kind, name_hash, name_cipher, content_cipher, content_hash, key_id, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (member_id, kind, name_hash) DO UPDATE
               SET name_cipher = EXCLUDED.name_cipher, content_cipher = EXCLUDED.content_cipher,
                   content_hash = EXCLUDED.content_hash, key_id = EXCLUDED.key_id, updated_at = EXCLUDED.updated_at
        """
        private const val MARK_SYNCED_SQL = """
            INSERT INTO career_sync_state (member_id, synced_at) VALUES (?, ?)
            ON CONFLICT (member_id) DO UPDATE SET synced_at = EXCLUDED.synced_at
        """
        private const val FIND_SYNCED_SQL = "SELECT synced_at FROM career_sync_state WHERE member_id = ?"
        private const val STALE_SQL = "SELECT EXISTS (SELECT 1 FROM career_sync_state WHERE synced_at < ?)"
    }

    override fun lock(memberId: Long) {
        jdbcTemplate.queryForObject(LOCK_SQL, Int::class.java, memberId)
    }

    override fun findSaved(memberId: Long): Map<CareerDocumentKey, SavedCareerDocument> =
        jdbcTemplate
            .query(FIND_SQL, { row, _ ->
                val key = CareerDocumentKey(CareerKind.valueOf(row.getString("kind")), row.getString("name_hash"))
                key to SavedCareerDocument(row.getString("content_hash"), row.getString("key_id"))
            }, memberId)
            .toMap()

    override fun upsert(
        memberId: Long,
        documents: List<EncryptedCareerDocument>,
    ) {
        val now = LocalDateTime.now()
        jdbcTemplate.batchUpdate(
            UPSERT_SQL,
            documents.map {
                arrayOf<Any>(memberId, it.key.kind.name, it.key.nameHash, it.nameCipher, it.contentCipher, it.contentHash, it.keyId, now)
            },
        )
    }

    override fun delete(
        memberId: Long,
        keys: Collection<CareerDocumentKey>,
    ) {
        jdbcTemplate.batchUpdate(DELETE_SQL, keys.map { arrayOf<Any>(memberId, it.kind.name, it.nameHash) })
    }

    override fun markSynced(
        memberId: Long,
        syncedAt: LocalDateTime,
    ) {
        jdbcTemplate.update(MARK_SYNCED_SQL, memberId, syncedAt)
    }

    override fun findSyncedAt(memberId: Long): LocalDateTime? =
        jdbcTemplate
            .query(FIND_SYNCED_SQL, { row, _ -> row.getObject("synced_at", LocalDateTime::class.java) }, memberId)
            .firstOrNull()

    override fun existsSyncedBefore(time: LocalDateTime): Boolean =
        jdbcTemplate.queryForObject(STALE_SQL, Boolean::class.java, time) == true
}
