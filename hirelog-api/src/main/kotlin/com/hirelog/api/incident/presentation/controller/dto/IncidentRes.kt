package com.hirelog.api.incident.presentation.controller.dto

import com.hirelog.api.incident.domain.IncidentResolution
import com.hirelog.api.incident.domain.IncidentStatus
import com.hirelog.api.incident.domain.SystemIncident
import java.time.LocalDateTime

data class IncidentRes(
    val id: Long,
    val source: String,
    val type: String,
    val message: String,
    val detail: Map<String, Any?>,
    val status: IncidentStatus,
    val occurrenceCount: Int,
    val firstOccurredAt: LocalDateTime,
    val lastOccurredAt: LocalDateTime,
    val notifiedAt: LocalDateTime?,
    val resolvedAt: LocalDateTime?,
    val resolution: IncidentResolution?
) {
    companion object {
        fun from(incident: SystemIncident) = IncidentRes(
            id = incident.id,
            source = incident.source,
            type = incident.type,
            message = incident.message,
            detail = incident.detail,
            status = incident.status,
            occurrenceCount = incident.occurrenceCount,
            firstOccurredAt = incident.firstOccurredAt,
            lastOccurredAt = incident.lastOccurredAt,
            notifiedAt = incident.notifiedAt,
            resolvedAt = incident.resolvedAt,
            resolution = incident.resolution
        )
    }
}
