package com.hirelog.api.job.presentation.controller

import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.job.application.summary.RatingQueueReadService
import com.hirelog.api.job.application.summary.RatingQueueView
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class RatingQueueController(
    private val service: RatingQueueReadService,
) {
    @GetMapping("/api/member-job-summary/rating-queue")
    fun get(
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<RatingQueueView> = ResponseEntity.ok(service.get(member.memberId))
}
