package com.hirelog.api.job.application.crawl

import com.hirelog.api.common.logging.log
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.job.application.crawl.port.CrawlCandidateCommand
import com.hirelog.api.job.application.intake.JdIntakePolicy
import com.hirelog.api.job.application.intake.model.DuplicateDecision
import com.hirelog.api.job.application.intake.model.IntakeHashes
import com.hirelog.api.job.application.snapshot.port.JobSnapshotCommand
import com.hirelog.api.job.application.summary.JobSummaryWriteService
import com.hirelog.api.job.application.summary.command.JobSummaryGenerateCommand
import com.hirelog.api.job.application.summary.pipeline.PositionClassifier
import com.hirelog.api.job.application.summary.pipeline.PostLlmProcessor
import com.hirelog.api.job.application.summary.pipeline.RuleBasedJobSummarizer
import com.hirelog.api.job.application.summary.port.JobSummaryQuery
import com.hirelog.api.job.domain.model.CrawlCandidate
import com.hirelog.api.job.domain.model.JobSnapshot
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 수집한 공고를 LLM 없이 저장하는 Service
 *
 * 트랜잭션 정책:
 * - 후보 1건 = 트랜잭션 1개 (행 잠금 + 공고 저장 + 상태 전이를 함께 커밋)
 * - 저장 실패는 롤백 뒤 별도 트랜잭션으로 시도 횟수를 기록
 *
 * 중복 정책:
 * - URL, 공고 ID, 게시일을 포함한 내용 해시 가운데 하나가 같은 것만 중복. 유사도 판정은 비슷한 다른 공고를 버려서 쓰지 않음
 */
@Service
class CrawlCandidateSubmitService(
    private val crawlCandidateCommand: CrawlCandidateCommand,
    private val postingMapper: WantedPostingMapper,
    private val summarizer: RuleBasedJobSummarizer,
    private val summaryQuery: JobSummaryQuery,
    private val intakePolicy: JdIntakePolicy,
    private val snapshotCommand: JobSnapshotCommand,
    private val postProcessor: PostLlmProcessor,
    private val incidentService: IncidentWriteService,
) {
    /**
     * @return 이 호출이 후보를 처리했으면 true, 다른 인스턴스가 잡았거나 PENDING 이 아니면 false
     */
    @Transactional
    fun submit(id: Long): Boolean {
        val candidate = crawlCandidateCommand.findPendingForSubmit(id) ?: return false

        if (store(candidate)) candidate.markSubmitted() else candidate.markDuplicate()
        crawlCandidateCommand.save(candidate)

        log.info(
            "[CRAWL_CANDIDATE_SUBMITTED] id={}, status={}, url={}",
            candidate.id,
            candidate.status,
            candidate.url,
        )
        return true
    }

    /**
     * @return 새로 저장했으면 true, 이미 있는 공고면 false
     */
    private fun store(candidate: CrawlCandidate): Boolean {
        val detail = requireNotNull(candidate.detail) { "detail is missing: ${candidate.url}" }
        if (summaryQuery.existsBySourceUrl(candidate.url)) return false

        val posting = postingMapper.map(detail, candidate.url, candidate.brandName, candidate.positionName)
        if (snapshotCommand.existsByPlatformAndExternalId(candidate.platform, posting.externalId)) return false

        val command = posting.command
        val hashes = hashesOf(command)
        val decision = intakePolicy.findHashDuplicate(hashes.canonicalHash)
        if (decision is DuplicateDecision.Duplicate) return false

        val result =
            summarizer.summarize(command).copy(
                positionName = PositionClassifier.classify(listOf(command.positionName) + posting.jobTags),
                careerType = posting.careerType,
                careerYears = posting.careerYears,
                conditions = posting.conditions,
            )
        postProcessor.executeForAdmin(
            snapshotCommand =
                JobSummaryWriteService.JobSnapshotCommand {
                    findOrRecord(posting, candidate.platform, hashes, decision)
                },
            llmResult = result,
            brandPositionName = command.positionName,
            sourceUrl = command.sourceUrl,
        )
        return true
    }

    // 같은 회사가 제목만 바꿔 같은 본문을 여러 공고에 씀. 본문만 해시하면 둘째부터 버려짐
    // 게시일이 다르면 다시 올린 공고라 새로 저장
    private fun hashesOf(command: JobSummaryGenerateCommand): IntakeHashes =
        intakePolicy.generateIntakeHashes(
            command.canonicalMap +
                mapOf(
                    "title" to listOf(command.brandName, command.positionName),
                    "openedDate" to listOfNotNull(command.openedDate?.toString()),
                ),
        )

    private fun findOrRecord(
        posting: WantedPostingMapper.WantedPosting,
        platform: String,
        hashes: IntakeHashes,
        decision: DuplicateDecision?,
    ): JobSnapshot {
        val command = posting.command
        if (decision is DuplicateDecision.Reprocessable) {
            return checkNotNull(snapshotCommand.findById(decision.existingSnapshotId)) {
                "Snapshot not found. id=${decision.existingSnapshotId}"
            }
        }
        val snapshot =
            JobSnapshot.create(
                sourceType = command.source,
                sourceUrl = command.sourceUrl,
                canonicalSections = command.canonicalMap,
                coreText = hashes.coreText,
                recruitmentPeriodType = command.recruitmentPeriodType,
                openedDate = command.openedDate,
                closedDate = command.closedDate,
                canonicalHash = hashes.canonicalHash,
                simHash = hashes.simHash,
                platform = platform,
                externalId = posting.externalId,
            )
        snapshotCommand.record(snapshot)
        return snapshot
    }

    /**
     * 저장 실패 기록
     *
     * 규칙:
     * - 잠금 조회로 PENDING 인 행에만 적용
     * - 다른 인스턴스가 이미 SUBMITTED 로 바꿨거나 잠그고 있으면 기록하지 않음
     *   (잠금 없이 덮어쓰면 SUBMITTED 가 PENDING 으로 되돌아가 다시 저장됨)
     * - 이어서 실패하면 같은 트랜잭션에서 장애로 기록하고 재시도는 계속함
     */
    @Transactional
    fun recordFailure(
        id: Long,
        message: String?,
    ) {
        val candidate = crawlCandidateCommand.findPendingForSubmit(id)
        if (candidate == null) {
            log.info("[CRAWL_CANDIDATE_FAILURE_SKIPPED] id={}, reason=not pending or locked", id)
            return
        }
        candidate.recordFailure(message)
        crawlCandidateCommand.save(candidate)

        log.warn(
            "[CRAWL_CANDIDATE_SUBMIT_FAILED] id={}, status={}, attemptCount={}, error={}",
            candidate.id,
            candidate.status,
            candidate.attemptCount,
            message,
        )
        if (candidate.needsAlert()) {
            incidentService.raise(
                IncidentKind.POSTING_STORE_FAILED,
                "수집한 공고를 저장하지 못했어요: ${candidate.brandName} · ${candidate.positionName}",
                mapOf("candidateId" to candidate.id, "url" to candidate.url, "error" to candidate.lastError),
            )
        }
    }
}
