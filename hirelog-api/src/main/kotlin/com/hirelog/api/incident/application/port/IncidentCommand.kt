package com.hirelog.api.incident.application.port

import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.incident.domain.IncidentResolution
import com.hirelog.api.incident.domain.SystemIncident

interface IncidentCommand {

    /** 같은 종류가 열려 있으면 횟수만 올림 */
    fun raise(kind: IncidentKind, message: String, detail: Map<String, Any?>)

    /** 열린 장애가 없으면 아무 일도 하지 않음 */
    fun resolveOpen(kind: IncidentKind, resolution: IncidentResolution)

    /** @return 열려 있던 장애를 닫았으면 true */
    fun resolveById(id: Long, resolution: IncidentResolution): Boolean

    /** 알리지 않은 열린 장애 한 건을 잠금. 다른 인스턴스가 잡은 행은 건너뜀 */
    fun lockNextUnnotified(): SystemIncident?

    fun markNotified(id: Long)
}
