package com.hirelog.api.relation.presentation.controller

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.job.domain.type.HiringStage
import com.hirelog.api.relation.application.memberjobsummary.JobSaveWriteService
import com.hirelog.api.relation.application.memberjobsummary.MemberJobSummaryReadService
import com.hirelog.api.relation.application.memberjobsummary.MemberJobSummaryWriteService
import com.hirelog.api.relation.application.memberjobsummary.view.CoverLetterView
import com.hirelog.api.relation.application.memberjobsummary.view.HiringStageView
import com.hirelog.api.relation.application.memberjobsummary.view.MemberJobSummaryListView
import com.hirelog.api.relation.application.view.AddCoverLetterReq
import com.hirelog.api.relation.application.view.AddStageReq
import com.hirelog.api.relation.application.view.ChangeSaveTypeReq
import com.hirelog.api.relation.application.view.CreateMemberJobSummaryCommand
import com.hirelog.api.relation.application.view.SaveLevelReq
import com.hirelog.api.relation.application.view.SaveLevelRes
import com.hirelog.api.relation.application.view.UpdateCoverLetterReq
import com.hirelog.api.relation.application.view.UpdateStageReq
import com.hirelog.api.relation.domain.type.HiringStageResult
import com.hirelog.api.relation.domain.type.MemberJobSummarySaveType
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/member-job-summary")
class MemberJobSummaryController(
    private val writeService: MemberJobSummaryWriteService,
    private val saveService: JobSaveWriteService,
    private val readService: MemberJobSummaryReadService,
) {
    /**
     * JD 저장
     *
     * 정책:
     * - member + jobSummary 조합은 유일
     * - 중복 저장 시 409
     */
    @PostMapping
    fun save(
        @Valid @RequestBody request: CreateMemberJobSummaryCommand,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        writeService.save(
            CreateMemberJobSummaryCommand(
                memberId = member.memberId,
                jobSummaryId = request.jobSummaryId,
                brandName = request.brandName,
                positionName = request.positionName,
                brandPositionName = request.brandPositionName,
                positionCategoryName = request.positionCategoryName,
            ),
        )

        return ResponseEntity.status(HttpStatus.CREATED).build()
    }

    /** 관심 단계를 골라 저장. 다시 보내면 단계만 바뀜 */
    @PutMapping("/{jobSummaryId}/save-level")
    fun saveWithLevel(
        @PathVariable jobSummaryId: Long,
        @RequestBody request: SaveLevelReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        saveService.save(member.memberId, jobSummaryId, request.level)
        return ResponseEntity.noContent().build()
    }

    /** 제외 풀기. 이미 없으면 아무것도 하지 않음 */
    @DeleteMapping("/{jobSummaryId}/save-level")
    fun clearLevel(
        @PathVariable jobSummaryId: Long,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        saveService.clearLevel(member.memberId, jobSummaryId)
        return ResponseEntity.noContent().build()
    }

    /**
     * 저장 상태 변경
     *
     * 정책:
     * - SAVED ↔ APPLY
     * - UNSAVED 는 회사 관심 단계도 함께 정리하고 남은 단계를 응답
     */
    @PatchMapping("/{jobSummaryId}/save-type")
    fun changeSaveType(
        @PathVariable jobSummaryId: Long,
        @Valid @RequestBody request: ChangeSaveTypeReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<SaveLevelRes> {
        if (request.saveType == MemberJobSummarySaveType.UNSAVED) {
            return ResponseEntity.ok(SaveLevelRes(saveService.unsave(member.memberId, jobSummaryId)))
        }

        writeService.changeSaveType(
            memberId = member.memberId,
            jobSummaryId = jobSummaryId,
            saveType = request.saveType,
        )

        return ResponseEntity.ok().build()
    }

    /**
     * 채용 단계 추가
     */
    @PostMapping("/{jobSummaryId}/stages")
    fun addStage(
        @PathVariable jobSummaryId: Long,
        @Valid @RequestBody request: AddStageReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        writeService.addStage(
            memberId = member.memberId,
            jobSummaryId = jobSummaryId,
            stage = request.stage,
            note = request.note,
            result = request.result,
        )

        return ResponseEntity.status(HttpStatus.CREATED).build()
    }

    /**
     * 채용 단계 수정
     */
    @PatchMapping("/{jobSummaryId}/stages")
    fun updateStage(
        @PathVariable jobSummaryId: Long,
        @Valid @RequestBody request: UpdateStageReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        writeService.updateStage(
            memberId = member.memberId,
            jobSummaryId = jobSummaryId,
            stage = request.stage,
            note = request.note,
            result = request.result,
        )

        return ResponseEntity.ok().build()
    }

    /**
     * 채용 단계 삭제
     */
    @DeleteMapping("/{jobSummaryId}/stages/{stage}")
    fun removeStage(
        @PathVariable jobSummaryId: Long,
        @PathVariable stage: HiringStage,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        writeService.removeStage(
            memberId = member.memberId,
            jobSummaryId = jobSummaryId,
            stage = stage,
        )

        return ResponseEntity.noContent().build()
    }

    /**
     * 내가 저장한 JD 목록 조회
     */
    @GetMapping
    fun getMySummaries(
        @RequestParam(required = false) saveType: MemberJobSummarySaveType?,
        @RequestParam(required = false) brandName: String?,
        @RequestParam(required = false) stage: HiringStage?,
        @RequestParam(required = false) result: HiringStageResult?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<PagedResult<MemberJobSummaryListView>> {
        val summaries =
            readService.getMySummaries(
                memberId = member.memberId,
                saveType = saveType,
                brandName = brandName,
                stage = stage,
                stageResult = result,
                page = page,
                size = size,
            )

        return ResponseEntity.ok(summaries)
    }

    /**
     * 채용 단계 목록 조회
     */
    @GetMapping("/{jobSummaryId}/stages")
    fun getStages(
        @PathVariable jobSummaryId: Long,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<List<HiringStageView>> {
        val stages =
            readService.getStages(
                memberId = member.memberId,
                jobSummaryId = jobSummaryId,
            )

        return ResponseEntity.ok(stages)
    }

    /**
     * 특정 JD 저장 여부 확인
     */
    @GetMapping("/{jobSummaryId}/exists")
    fun exists(
        @PathVariable jobSummaryId: Long,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Map<String, Boolean>> {
        val exists =
            readService.exists(
                memberId = member.memberId,
                jobSummaryId = jobSummaryId,
            )

        return ResponseEntity.ok(mapOf("exists" to exists))
    }

    /**
     * 자기소개서 추가
     */
    @PostMapping("/{jobSummaryId}/cover-letters")
    fun addCoverLetter(
        @PathVariable jobSummaryId: Long,
        @Valid @RequestBody request: AddCoverLetterReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        writeService.addCoverLetter(
            memberId = member.memberId,
            jobSummaryId = jobSummaryId,
            question = request.question,
            content = request.content,
            sortOrder = request.sortOrder,
        )

        return ResponseEntity.status(HttpStatus.CREATED).build()
    }

    /**
     * 자기소개서 수정
     */
    @PatchMapping("/{jobSummaryId}/cover-letters/{coverLetterId}")
    fun updateCoverLetter(
        @PathVariable jobSummaryId: Long,
        @PathVariable coverLetterId: Long,
        @Valid @RequestBody request: UpdateCoverLetterReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        writeService.updateCoverLetter(
            memberId = member.memberId,
            jobSummaryId = jobSummaryId,
            coverLetterId = coverLetterId,
            question = request.question,
            content = request.content,
            sortOrder = request.sortOrder,
        )

        return ResponseEntity.ok().build()
    }

    /**
     * 자기소개서 삭제
     */
    @DeleteMapping("/{jobSummaryId}/cover-letters/{coverLetterId}")
    fun removeCoverLetter(
        @PathVariable jobSummaryId: Long,
        @PathVariable coverLetterId: Long,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        writeService.removeCoverLetter(
            memberId = member.memberId,
            jobSummaryId = jobSummaryId,
            coverLetterId = coverLetterId,
        )

        return ResponseEntity.noContent().build()
    }

    /**
     * 자기소개서 목록 조회
     */
    @GetMapping("/{jobSummaryId}/cover-letters")
    fun getCoverLetters(
        @PathVariable jobSummaryId: Long,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<List<CoverLetterView>> {
        val letters =
            readService.getCoverLetters(
                memberId = member.memberId,
                jobSummaryId = jobSummaryId,
            )

        return ResponseEntity.ok(letters)
    }
}
