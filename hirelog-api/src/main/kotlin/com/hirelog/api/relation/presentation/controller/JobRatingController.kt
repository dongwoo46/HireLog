package com.hirelog.api.relation.presentation.controller

import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.relation.application.memberjobsummary.JobRatingWriteService
import com.hirelog.api.relation.presentation.controller.dto.JobRatingReq
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 공고 평점. 본인 것만 바꿈 */
@RestController
@RequestMapping("/api/member-job-summary/{jobSummaryId}/rating")
class JobRatingController(
    private val service: JobRatingWriteService,
) {
    @PutMapping
    fun rate(
        @PathVariable jobSummaryId: Long,
        @RequestBody request: JobRatingReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        service.rate(member.memberId, jobSummaryId, request.toRating())
        return ResponseEntity.noContent().build()
    }

    @DeleteMapping
    fun clear(
        @PathVariable jobSummaryId: Long,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        service.clear(member.memberId, jobSummaryId)
        return ResponseEntity.noContent().build()
    }
}
