package com.hirelog.api.relation.presentation.controller

import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.company.application.PensionWorkplaceSearchService
import com.hirelog.api.company.application.PensionWorkplaceSearchView
import com.hirelog.api.relation.application.jobpreference.ChosenWorkplace
import com.hirelog.api.relation.application.jobpreference.CurrentCompanyChoice
import com.hirelog.api.relation.application.jobpreference.CurrentCompanyService
import com.hirelog.api.relation.application.jobpreference.CurrentCompanyView
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** companyProfileId, wantedAddress, workplace 중 하나만 보냄 */
data class CurrentCompanyReq(
    val companyProfileId: Long? = null,
    val wantedAddress: String? = null,
    val formerName: String? = null,
    val workplace: ChosenWorkplace? = null,
)

/** 공고와 견줄 지금 회사. 본인 것만 읽고 바꿈 */
@RestController
@RequestMapping("/api/member-job-preference/current-company")
class CurrentCompanyController(
    private val service: CurrentCompanyService,
    private val workplaceSearch: PensionWorkplaceSearchService,
) {
    /** 모은 회사에 없을 때 국민연금 가입 사업장에서 찾음 */
    @GetMapping("/workplaces")
    fun searchWorkplaces(
        @RequestParam name: String,
        @CurrentUser member: AuthenticatedMember,
    ): PensionWorkplaceSearchView = workplaceSearch.search(member.memberId, name)

    /** 고르거나 등록하지 않았으면 204 */
    @GetMapping
    fun get(
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<CurrentCompanyView> {
        val current = service.get(member.memberId) ?: return ResponseEntity.noContent().build()
        return ResponseEntity.ok(current)
    }

    @PutMapping
    fun change(
        @RequestBody request: CurrentCompanyReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        service.change(
            member.memberId,
            CurrentCompanyChoice.of(request.companyProfileId, request.wantedAddress, request.formerName, request.workplace),
        )
        return ResponseEntity.noContent().build()
    }

    @DeleteMapping
    fun clear(
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        service.clear(member.memberId)
        return ResponseEntity.noContent().build()
    }
}
