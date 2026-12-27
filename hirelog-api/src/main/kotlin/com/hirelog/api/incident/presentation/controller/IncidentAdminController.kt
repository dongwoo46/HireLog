package com.hirelog.api.incident.presentation.controller

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.incident.application.IncidentReadService
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.domain.IncidentStatus
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.presentation.controller.dto.IncidentOverviewRes
import com.hirelog.api.incident.presentation.controller.dto.IncidentRes
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/admin/incidents")
@PreAuthorize("hasRole('ADMIN')")
class IncidentAdminController(
    private val readService: IncidentReadService,
    private val writeService: IncidentWriteService,
) {
    @GetMapping
    fun getIncidents(
        @RequestParam status: IncidentStatus?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): ResponseEntity<PagedResult<IncidentRes>> = ResponseEntity.ok(readService.findPage(status, page, size).map { IncidentRes.from(it) })

    @GetMapping("/runs")
    fun getRuns(
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
        @RequestParam(defaultValue = PipelineRun.WANTED_CRAWL) job: String,
    ): ResponseEntity<PagedResult<IncidentOverviewRes.RunRes>> =
        ResponseEntity.ok(readService.findRuns(page, size, job).map { IncidentOverviewRes.RunRes.from(it) })

    @GetMapping("/overview")
    fun getOverview(): ResponseEntity<IncidentOverviewRes> = ResponseEntity.ok(IncidentOverviewRes.from(readService.overview()))

    @PatchMapping("/{id}/resolve")
    fun resolve(
        @PathVariable id: Long,
    ): ResponseEntity<Void> {
        writeService.resolveByAdmin(id)
        return ResponseEntity.noContent().build()
    }
}
