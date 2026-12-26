package com.hirelog.api.incident.presentation.controller

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.incident.application.IncidentReadService
import com.hirelog.api.incident.domain.IncidentStatus
import com.hirelog.api.incident.presentation.controller.dto.PublicIncidentRes
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * 로그인 없이 보는 장애 기록 (MCP 용). 내부 정보가 든 detail 은 응답에서 제외
 */
@RestController
@RequestMapping("/api/public/incidents")
class IncidentPublicController(
    private val readService: IncidentReadService
) {

    @GetMapping
    fun getIncidents(
        @RequestParam status: IncidentStatus?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int
    ): ResponseEntity<PagedResult<PublicIncidentRes>> =
        ResponseEntity.ok(readService.findPage(status, page, size).map { PublicIncidentRes.from(it) })
}
