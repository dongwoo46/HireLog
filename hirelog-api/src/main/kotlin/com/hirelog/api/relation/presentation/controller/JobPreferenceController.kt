package com.hirelog.api.relation.presentation.controller

import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.relation.application.jobpreference.JobPreference
import com.hirelog.api.relation.application.jobpreference.JobPreferenceService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/** 공고를 비교할 내 기준. 본인 것만 읽고 바꿈 */
@RestController
@RequestMapping("/api/member-job-preference")
class JobPreferenceController(
    private val service: JobPreferenceService,
) {
    @GetMapping
    fun get(
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<JobPreference> = ResponseEntity.ok(service.get(member.memberId))

    /** 저장하거나 지원한 공고에 나온 기술 */
    @GetMapping("/skill-candidates")
    fun getSkillCandidates(
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<List<String>> = ResponseEntity.ok(service.findSkillCandidates(member.memberId))

    @PutMapping
    fun save(
        @RequestBody request: JobPreference,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        service.save(member.memberId, request)
        return ResponseEntity.noContent().build()
    }
}
