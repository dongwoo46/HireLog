package com.hirelog.api.job.presentation.controller

import com.hirelog.api.common.config.security.AuthenticatedMember
import com.hirelog.api.common.config.security.CurrentUser
import com.hirelog.api.company.application.CompanyInfoReadService
import com.hirelog.api.company.application.view.CompanyInfoView
import com.hirelog.api.job.application.intake.JdIntakeService
import com.hirelog.api.job.application.intake.UrlIntakeResult
import com.hirelog.api.job.application.summary.JobPositionCorrectionService
import com.hirelog.api.job.application.summary.JobSummaryDetailReadService
import com.hirelog.api.job.application.summary.JobSummaryReadService
import com.hirelog.api.job.application.summary.JobSummaryWriteService
import com.hirelog.api.job.application.summary.query.JobSummarySearchResult
import com.hirelog.api.job.application.summary.view.JobSummaryDetailView
import com.hirelog.api.job.presentation.controller.dto.request.JobSummaryOcrReq
import com.hirelog.api.job.presentation.controller.dto.request.JobSummaryPositionReq
import com.hirelog.api.job.presentation.controller.dto.request.JobSummarySearchReq
import com.hirelog.api.job.presentation.controller.dto.request.JobSummaryTextReq
import com.hirelog.api.job.presentation.controller.dto.request.JobSummaryUrlReq
import com.hirelog.api.job.presentation.controller.dto.response.JobSummaryUrlRes
import jakarta.validation.Valid
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/job-summary")
class JobSummaryController(
    private val jdIntakeService: JdIntakeService,
    private val readService: JobSummaryReadService,
    private val jobSummaryWriteService: JobSummaryWriteService,
    private val companyInfoReadService: CompanyInfoReadService,
    private val positionCorrectionService: JobPositionCorrectionService,
    private val detailReadService: JobSummaryDetailReadService,
) {
    /**
     * JobSummary OpenSearch 검색
     *
     * 검색 기능:
     * - 키워드 검색 (한글/영어)
     * - 필터: careerType, brandId, companyId, positionId, techStacks
     * - 정렬: 최신순, 오래된순, 관련도순
     * - 페이징
     */
    @GetMapping("/search")
    fun search(
        request: JobSummarySearchReq,
        @CurrentUser member: AuthenticatedMember?,
    ): ResponseEntity<JobSummarySearchResult> {
        val result = readService.search(request.toQuery(), member?.memberId)
        return ResponseEntity.ok(result)
    }

    @GetMapping("/tech-stacks")
    fun searchTechStacks(
        @RequestParam(required = false) keyword: String?,
        @RequestParam(defaultValue = "30") size: Int,
    ): ResponseEntity<List<String>> = ResponseEntity.ok(readService.searchTechStacks(keyword, size))

    /**
     * JobSummary 상세 조회
     *
     * 응답:
     * - JobSummary 전체 필드 + Insight + Reviews
     * - 현재 사용자의 저장 상태 (memberJobSummaryId, memberSaveType)
     * - 비활성화된 JobSummary는 조회 불가
     */
    @GetMapping("/{id}")
    fun getDetail(
        @PathVariable id: Long,
        @CurrentUser member: AuthenticatedMember?,
    ): ResponseEntity<JobSummaryDetailView> {
        val detail =
            detailReadService.getDetail(id, member?.memberId)
                ?: throw IllegalArgumentException("JobSummary not found: $id")
        return ResponseEntity.ok(detail)
    }

    /**
     * 공고를 낸 회사 정보
     *
     * 아직 모으지 못했거나 직접 등록한 공고면 204. 상세와 나눠 회사 조회가 실패해도 본문은 열림
     */
    @GetMapping("/{id}/company")
    fun getCompany(
        @PathVariable id: Long,
    ): ResponseEntity<CompanyInfoView> {
        val company =
            readService.getDetail(id, null)?.sourceUrl?.let(companyInfoReadService::findByPostingUrl)
                ?: return ResponseEntity.noContent().build()
        return ResponseEntity.ok(company)
    }

    /**
     * JD 텍스트 요약 요청
     *
     * 처리 방식:
     * - 비동기 파이프라인 진입
     * - 즉시 200 반환
     *
     * 주의:
     * - LLM 벤더는 내부 구현
     */
    @PostMapping("/text")
    fun requestTextSummary(
        @Valid @RequestBody request: JobSummaryTextReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        jdIntakeService.requestText(
            memberId = member.memberId,
            brandName = request.brandName,
            brandPositionName = request.brandPositionName,
            text = request.jdText,
        )

        return ResponseEntity.ok().build()
    }

    /**
     * OCR 기반 JD 요약 요청
     *
     * 처리 방식:
     * - 이미지 파일 저장 후 비동기 파이프라인 진입
     * - 즉시 200 반환
     */
    @PostMapping(
        value = ["/ocr"],
        consumes = [MediaType.MULTIPART_FORM_DATA_VALUE],
    )
    fun requestOcrSummary(
        @ModelAttribute @Valid request: JobSummaryOcrReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Map<String, String>> {
        val requestId =
            jdIntakeService.requestOcr(
                memberId = member.memberId,
                brandName = request.brandName,
                brandPositionName = request.brandPositionName,
                imageFiles = request.images,
            )

        return ResponseEntity.ok(mapOf("requestId" to requestId))
    }

    /**
     * URL 기반 JD 요약 요청
     *
     * 처리 방식:
     * - 중복 체크 후 기존 JobSummary 있으면 즉시 반환
     * - 신규면 비동기 파이프라인에 전달
     */
    @PostMapping("/url")
    fun requestUrlSummary(
        @Valid @RequestBody request: JobSummaryUrlReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<JobSummaryUrlRes> =
        when (
            val result =
                jdIntakeService.requestUrl(
                    memberId = member.memberId,
                    brandName = request.brandName,
                    brandPositionName = request.brandPositionName,
                    url = request.url,
                )
        ) {
            is UrlIntakeResult.Duplicate -> ResponseEntity.ok(JobSummaryUrlRes.duplicateOf(result.existing))
            is UrlIntakeResult.NewRequest -> ResponseEntity.ok(JobSummaryUrlRes.newRequest(result.requestId))
        }

    /**
     * 공고의 직무 고치기 (admin 전용). 모든 사용자에게 고친 직무가 보임
     */
    @PatchMapping("/{id}/position")
    @PreAuthorize("hasRole('ADMIN')")
    fun correctPosition(
        @PathVariable id: Long,
        @Valid @RequestBody request: JobSummaryPositionReq,
        @CurrentUser member: AuthenticatedMember,
    ): ResponseEntity<Void> {
        positionCorrectionService.correct(id, request.positionId, member.memberId)
        return ResponseEntity.noContent().build()
    }

    /**
     * JobSummary 비활성화 (admin 전용)
     *
     * 처리 방식:
     * - isActive = false 설정
     * - Outbox 이벤트 발행 → OpenSearch 문서 삭제
     */
    @PatchMapping("/{id}/deactivate")
    @PreAuthorize("hasRole('ADMIN')")
    fun deactivate(
        @PathVariable id: Long,
    ): ResponseEntity<Void> {
        jobSummaryWriteService.deactivate(id)
        return ResponseEntity.noContent().build()
    }

    /**
     * JobSummary 재활성화 (admin 전용)
     *
     * 처리 방식:
     * - isActive = true 설정
     * - Outbox 이벤트 발행 → OpenSearch 문서 재인덱싱
     */
    @PatchMapping("/{id}/activate")
    @PreAuthorize("hasRole('ADMIN')")
    fun activate(
        @PathVariable id: Long,
    ): ResponseEntity<Void> {
        jobSummaryWriteService.activate(id)
        return ResponseEntity.noContent().build()
    }
}
