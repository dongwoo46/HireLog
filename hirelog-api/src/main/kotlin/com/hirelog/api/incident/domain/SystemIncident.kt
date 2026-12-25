package com.hirelog.api.incident.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.Immutable
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.LocalDateTime

/**
 * 장애 기록 한 건 (읽기 전용)
 *
 * 수집기(Python)와 함께 쓰는 표라 쓰기는 두 쪽 모두 SQL upsert 로만 함
 */
@Entity
@Immutable
@Table(name = "system_incident")
class SystemIncident protected constructor(

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0L,

    @Column(name = "source", nullable = false, length = 50)
    val source: String,

    @Column(name = "type", nullable = false, length = 50)
    val type: String,

    @Column(name = "message", nullable = false, length = 500)
    val message: String,

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "detail", nullable = false, columnDefinition = "jsonb")
    val detail: Map<String, Any?>,

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    val status: IncidentStatus,

    @Column(name = "occurrence_count", nullable = false)
    val occurrenceCount: Int,

    @Column(name = "first_occurred_at", nullable = false)
    val firstOccurredAt: LocalDateTime,

    @Column(name = "last_occurred_at", nullable = false)
    val lastOccurredAt: LocalDateTime,

    @Column(name = "notified_at")
    val notifiedAt: LocalDateTime?,

    @Column(name = "resolved_at")
    val resolvedAt: LocalDateTime?,

    @Enumerated(EnumType.STRING)
    @Column(name = "resolution", length = 20)
    val resolution: IncidentResolution?
)
