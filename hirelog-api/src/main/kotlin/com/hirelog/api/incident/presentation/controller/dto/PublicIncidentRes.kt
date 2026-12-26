package com.hirelog.api.incident.presentation.controller.dto

import com.hirelog.api.incident.domain.IncidentStatus
import com.hirelog.api.incident.domain.SystemIncident
import java.time.LocalDateTime

data class PublicIncidentRes(
    val source: String,
    val type: String,
    val message: String,
    val status: IncidentStatus,
    val occurrenceCount: Int,
    val firstOccurredAt: LocalDateTime,
    val lastOccurredAt: LocalDateTime,
    val resolvedAt: LocalDateTime?
) {
    companion object {
        fun from(incident: SystemIncident) = PublicIncidentRes(
            source = incident.source,
            type = incident.type,
            message = incident.message,
            status = incident.status,
            occurrenceCount = incident.occurrenceCount,
            firstOccurredAt = incident.firstOccurredAt,
            lastOccurredAt = incident.lastOccurredAt,
            resolvedAt = incident.resolvedAt
        )
    }
}
