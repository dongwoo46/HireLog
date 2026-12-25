package com.hirelog.api.incident.application

import com.hirelog.api.common.exception.EntityNotFoundException
import com.hirelog.api.common.logging.log
import com.hirelog.api.incident.application.port.IncidentCommand
import com.hirelog.api.incident.application.port.IncidentQuery
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.incident.domain.IncidentResolution
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class IncidentWriteService(
    private val command: IncidentCommand,
    private val query: IncidentQuery
) {

    @Transactional
    fun raise(kind: IncidentKind, message: String, detail: Map<String, Any?> = emptyMap()) {
        command.raise(kind, message, detail)
        log.error("[SYSTEM_INCIDENT_RAISED] source={}, type={}, detail={}", kind.source, kind, detail)
    }

    @Transactional
    fun resolveAutomatically(kind: IncidentKind) {
        command.resolveOpen(kind, IncidentResolution.AUTO)
    }

    /** 이미 해결된 장애면 그대로 둠 (화면에서 두 번 누른 경우) */
    @Transactional
    fun resolveByAdmin(id: Long) {
        if (command.resolveById(id, IncidentResolution.MANUAL)) return
        if (!query.existsById(id)) throw EntityNotFoundException("SystemIncident", id)
    }
}
