package com.hirelog.api.incident.infra.persistence.jpa

import com.fasterxml.jackson.databind.ObjectMapper
import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.incident.application.port.IncidentCommand
import com.hirelog.api.incident.application.port.IncidentQuery
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.incident.domain.IncidentResolution
import com.hirelog.api.incident.domain.IncidentStatus
import com.hirelog.api.incident.domain.SystemIncident
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Component

@Component
class IncidentJpaAdapter(
    private val repository: SystemIncidentJpaRepository,
    private val objectMapper: ObjectMapper
) : IncidentCommand, IncidentQuery {

    companion object {
        private const val MAX_MESSAGE_LENGTH = 500
        private val LATEST_FIRST = Sort.by(Sort.Order.desc("lastOccurredAt"), Sort.Order.desc("id"))
    }

    override fun raise(kind: IncidentKind, message: String, detail: Map<String, Any?>) {
        repository.raise(
            source = kind.source,
            type = kind.name,
            message = message.take(MAX_MESSAGE_LENGTH),
            detail = objectMapper.writeValueAsString(detail)
        )
    }

    override fun resolveOpen(kind: IncidentKind, resolution: IncidentResolution) {
        repository.resolveOpen(kind.source, kind.name, resolution.name)
    }

    override fun resolveById(id: Long, resolution: IncidentResolution): Boolean =
        repository.resolveById(id, resolution.name) > 0

    override fun lockNextUnnotified(): SystemIncident? = repository.lockNextUnnotified()

    override fun markNotified(id: Long) {
        repository.markNotified(id)
    }

    override fun findPage(status: IncidentStatus?, page: Int, size: Int): PagedResult<SystemIncident> {
        val pageable = PageRequest.of(page, size, LATEST_FIRST)
        val found = if (status == null) repository.findAll(pageable) else repository.findByStatus(status, pageable)
        return PagedResult.of(found.content, page, size, found.totalElements)
    }

    override fun countOpen(): Long = repository.countByStatus(IncidentStatus.OPEN)

    override fun existsById(id: Long): Boolean = repository.existsById(id)
}
