package com.hirelog.api.company.presentation.controller

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.company.application.CompanyAddService
import com.hirelog.api.company.application.CompanyProfileReadService
import com.hirelog.api.company.application.view.CompanyProfileDetailView
import com.hirelog.api.company.application.view.CompanyProfileListView
import com.hirelog.api.company.presentation.controller.dto.CompanyAddReq
import com.hirelog.api.company.presentation.controller.dto.CompanyAddedRes
import com.hirelog.api.company.presentation.controller.dto.CompanyListFilterReq
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** 수집한 회사 정보. 관리자용 company 테이블(/api/companies)과 다름 */
@RestController
@RequestMapping("/api/company-profiles")
class CompanyProfileController(
    private val readService: CompanyProfileReadService,
    private val addService: CompanyAddService,
) {
    @PostMapping
    fun add(
        @RequestBody request: CompanyAddReq,
    ): ResponseEntity<CompanyAddedRes> {
        val id = addService.add(request.wantedAddress, request.workplace)
        return ResponseEntity.status(HttpStatus.CREATED).body(CompanyAddedRes(id))
    }

    @GetMapping
    fun getCompanies(
        @RequestParam query: String?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
        @ModelAttribute filter: CompanyListFilterReq,
    ): ResponseEntity<PagedResult<CompanyProfileListView>> = ResponseEntity.ok(readService.findPage(query, page, size, filter.toFilter()))

    @GetMapping("/industries")
    fun getIndustries(): ResponseEntity<List<String>> = ResponseEntity.ok(readService.findIndustries())

    @GetMapping("/{id}")
    fun getCompany(
        @PathVariable id: Long,
    ): ResponseEntity<CompanyProfileDetailView> {
        val detail = readService.findDetail(id) ?: return ResponseEntity.notFound().build()
        return ResponseEntity.ok(detail)
    }
}
