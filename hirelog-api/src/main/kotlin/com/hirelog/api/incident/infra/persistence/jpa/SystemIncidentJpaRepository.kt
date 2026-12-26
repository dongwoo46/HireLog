package com.hirelog.api.incident.infra.persistence.jpa

import com.hirelog.api.incident.domain.IncidentStatus
import com.hirelog.api.incident.domain.SystemIncident
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

/**
 * 시각은 모두 DB 의 한국 시각. 수집기(Python)와 같은 식을 써야 두 쪽 기록의 순서가 맞음
 */
interface SystemIncidentJpaRepository : JpaRepository<SystemIncident, Long> {

    fun findByStatus(status: IncidentStatus, pageable: Pageable): Page<SystemIncident>

    fun countByStatus(status: IncidentStatus): Long

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        INSERT INTO system_incident (source, type, message, detail, first_occurred_at, last_occurred_at)
        VALUES (:source, :type, :message, CAST(:detail AS jsonb),
                timezone('Asia/Seoul', now()), timezone('Asia/Seoul', now()))
        ON CONFLICT (source, type) WHERE status = 'OPEN' DO UPDATE
           SET message = EXCLUDED.message, detail = EXCLUDED.detail,
               last_occurred_at = EXCLUDED.last_occurred_at,
               occurrence_count = system_incident.occurrence_count + 1
        """,
        nativeQuery = true
    )
    fun raise(
        @Param("source") source: String,
        @Param("type") type: String,
        @Param("message") message: String,
        @Param("detail") detail: String
    ): Int

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        UPDATE system_incident
           SET status = 'RESOLVED', resolution = :resolution, resolved_at = timezone('Asia/Seoul', now())
         WHERE source = :source AND type = :type AND status = 'OPEN'
        """,
        nativeQuery = true
    )
    fun resolveOpen(
        @Param("source") source: String,
        @Param("type") type: String,
        @Param("resolution") resolution: String
    ): Int

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = """
        UPDATE system_incident
           SET status = 'RESOLVED', resolution = :resolution, resolved_at = timezone('Asia/Seoul', now())
         WHERE id = :id AND status = 'OPEN'
        """,
        nativeQuery = true
    )
    fun resolveById(@Param("id") id: Long, @Param("resolution") resolution: String): Int

    @Query(
        value = """
        SELECT * FROM system_incident
         WHERE status = 'OPEN' AND notified_at IS NULL
         ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED
        """,
        nativeQuery = true
    )
    fun lockNextUnnotified(): SystemIncident?

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
        value = "UPDATE system_incident SET notified_at = timezone('Asia/Seoul', now()) WHERE id = :id",
        nativeQuery = true
    )
    fun markNotified(@Param("id") id: Long): Int
}
