package com.hirelog.api.incident.application.port

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.incident.domain.IncidentStatus
import com.hirelog.api.incident.domain.SystemIncident

interface IncidentQuery {

    /** 최근에 일어난 순 */
    fun findPage(status: IncidentStatus?, page: Int, size: Int): PagedResult<SystemIncident>

    fun countOpen(): Long

    fun existsById(id: Long): Boolean
}
