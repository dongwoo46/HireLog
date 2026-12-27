package com.hirelog.api.job.presentation.controller

import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.job.application.summary.JobComparisonService
import com.hirelog.api.job.application.summary.JobComparisonView
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestController

@RestController
class JobComparisonController(
    private val service: JobComparisonService,
) {
    /** 로그인 필수. 상세와 나눠 비교가 실패해도 본문은 열림 */
    @GetMapping("/api/job-summary/{id}/comparison")
    fun compare(
        @PathVariable id: Long,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<JobComparisonView> = ResponseEntity.ok(service.compare(id, member.memberId))
}
