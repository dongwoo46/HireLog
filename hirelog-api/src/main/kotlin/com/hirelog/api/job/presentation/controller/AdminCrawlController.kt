package com.hirelog.api.job.presentation.controller

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.job.application.crawl.CrawlCandidateReadService
import com.hirelog.api.job.application.crawl.port.AdminCrawlPort
import com.hirelog.api.job.application.crawl.view.CrawlCandidateResult
import com.hirelog.api.job.presentation.controller.dto.response.AdminCrawlCandidateRes
import com.hirelog.api.job.presentation.controller.dto.response.AdminCrawlStartRes
import com.hirelog.api.job.presentation.controller.dto.response.AdminCrawlStatusRes
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/**
 * Admin 원티드 수동 수집 컨트롤러
 *
 * 수집은 Python 쪽에서 백그라운드로 실행된다.
 * 실행 중이거나 최소 간격 안인 요청은 오류가 아니라 outcome 으로 구분해 200 으로 응답한다.
 */
@RestController
@RequestMapping("/api/admin/crawl")
@PreAuthorize("hasRole('ADMIN')")
class AdminCrawlController(
    private val adminCrawlPort: AdminCrawlPort,
    private val candidateReadService: CrawlCandidateReadService
) {

    @GetMapping("/wanted/candidates")
    fun getCandidates(
        @RequestParam result: CrawlCandidateResult?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int
    ): ResponseEntity<PagedResult<AdminCrawlCandidateRes>> =
        ResponseEntity.ok(candidateReadService.findPage(result, page, size).map { AdminCrawlCandidateRes.from(it) })

    @PostMapping("/wanted")
    fun startWanted(): ResponseEntity<AdminCrawlStartRes> =
        ResponseEntity.ok(AdminCrawlStartRes.from(adminCrawlPort.start()))

    @GetMapping("/wanted/status")
    fun wantedStatus(): ResponseEntity<AdminCrawlStatusRes> =
        ResponseEntity.ok(AdminCrawlStatusRes.from(adminCrawlPort.status()))
}
