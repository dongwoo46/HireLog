package com.hirelog.api.relation.infra.persistence.jpa.repository

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.job.domain.model.QJobSummary.jobSummary
import com.hirelog.api.job.domain.type.HiringStage
import com.hirelog.api.relation.application.memberjobsummary.view.CoverLetterView
import com.hirelog.api.relation.application.memberjobsummary.view.HiringStageView
import com.hirelog.api.relation.application.memberjobsummary.view.JobSummarySavedStateView
import com.hirelog.api.relation.application.memberjobsummary.view.MemberJobSummaryListView
import com.hirelog.api.relation.domain.model.QCoverLetter.coverLetter
import com.hirelog.api.relation.domain.model.QHiringStageRecord.hiringStageRecord
import com.hirelog.api.relation.domain.model.QMemberJobSummary.memberJobSummary
import com.hirelog.api.relation.domain.type.HiringStageResult
import com.hirelog.api.relation.domain.type.MemberJobSummarySaveType
import com.querydsl.core.types.dsl.BooleanExpression
import com.querydsl.core.types.dsl.Expressions
import com.querydsl.jpa.JPAExpressions
import com.querydsl.jpa.impl.JPAQueryFactory
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@Repository
@Transactional(readOnly = true)
class MemberJobSummaryJpaQueryDsl(
    private val queryFactory: JPAQueryFactory,
) {
    fun existsAnyByMemberId(memberId: Long): Boolean {
        // member_job_summary에 1건이라도 존재하면 true
        return queryFactory
            .selectOne()
            .from(memberJobSummary)
            .where(memberJobSummary.memberId.eq(memberId))
            .fetchFirst() != null
    }

    fun findMySummaries(
        memberId: Long,
        saveType: MemberJobSummarySaveType?,
        brandName: String?,
        stage: HiringStage?,
        stageResult: HiringStageResult?,
        page: Int,
        size: Int,
    ): PagedResult<MemberJobSummaryListView> {
        require(page >= 0) { "page must be >= 0" }
        require(size in 1..100) { "size must be between 1 and 100" }

        val brandNameCondition = buildBrandNameCondition(brandName)

        val stageCondition =
            if (stage != null || stageResult != null) {
                JPAExpressions
                    .selectOne()
                    .from(hiringStageRecord)
                    .where(
                        hiringStageRecord.memberJobSummaryId.eq(memberJobSummary.id),
                        stage?.let { hiringStageRecord.stage.eq(it) },
                        stageResult?.let { result -> hiringStageRecord.result.eq(result) },
                    ).exists()
            } else {
                null
            }

        val tuples =
            queryFactory
                .select(
                    memberJobSummary.id,
                    memberJobSummary.jobSummaryId,
                    memberJobSummary.brandName,
                    memberJobSummary.positionName,
                    memberJobSummary.brandPositionName,
                    memberJobSummary.positionCategoryName,
                    memberJobSummary.saveType,
                    memberJobSummary.careerType,
                    memberJobSummary.companyDomain,
                    memberJobSummary.companySize,
                    memberJobSummary.createdAt,
                    jobSummary.createdAt,
                    jobSummary.postingStatus,
                    jobSummary.closedDate,
                ).from(memberJobSummary)
                .leftJoin(jobSummary)
                .on(jobSummary.id.eq(memberJobSummary.jobSummaryId))
                .where(
                    memberJobSummary.memberId.eq(memberId),
                    saveTypeCondition(saveType),
                    brandNameCondition,
                    stageCondition,
                ).orderBy(memberJobSummary.createdAt.desc())
                .offset((page * size).toLong())
                .limit(size.toLong())
                .fetch()

        val content =
            tuples.map { tuple ->
                MemberJobSummaryListView(
                    memberJobSummaryId = tuple[memberJobSummary.id]!!,
                    jobSummaryId = tuple[memberJobSummary.jobSummaryId]!!,
                    brandName = tuple[memberJobSummary.brandName]!!,
                    positionName = tuple[memberJobSummary.positionName]!!,
                    brandPositionName = tuple[memberJobSummary.brandPositionName]!!,
                    positionCategoryName = tuple[memberJobSummary.positionCategoryName]!!,
                    saveType = tuple[memberJobSummary.saveType]!!,
                    careerType = tuple[memberJobSummary.careerType],
                    companyDomain = tuple[memberJobSummary.companyDomain],
                    companySize = tuple[memberJobSummary.companySize],
                    createdAt = tuple[memberJobSummary.createdAt]!!,
                    postedAt = tuple[jobSummary.createdAt],
                    closed = tuple[jobSummary.postingStatus]?.isClosedOn(LocalDate.now(), tuple[jobSummary.closedDate]) == true,
                    closedDate = tuple[jobSummary.closedDate],
                )
            }

        val total =
            queryFactory
                .select(memberJobSummary.count())
                .from(memberJobSummary)
                .where(
                    memberJobSummary.memberId.eq(memberId),
                    saveTypeCondition(saveType),
                    brandNameCondition,
                    stageCondition,
                ).fetchOne() ?: 0L

        return PagedResult.of(content, page, size, total)
    }

    fun findStages(
        memberId: Long,
        jobSummaryId: Long,
    ): List<HiringStageView> {
        val memberJobSummaryId =
            queryFactory
                .select(memberJobSummary.id)
                .from(memberJobSummary)
                .where(
                    memberJobSummary.memberId.eq(memberId),
                    memberJobSummary.jobSummaryId.eq(jobSummaryId),
                ).fetchOne()
                ?: throw NoSuchElementException(
                    "MemberJobSummary not found (memberId=$memberId, jobSummaryId=$jobSummaryId)",
                )

        return queryFactory
            .select(
                hiringStageRecord.stage,
                hiringStageRecord.note,
                hiringStageRecord.result,
                hiringStageRecord.recordedAt,
            ).from(hiringStageRecord)
            .where(
                hiringStageRecord.memberJobSummaryId.eq(memberJobSummaryId),
            ).orderBy(hiringStageRecord.recordedAt.asc())
            .fetch()
            .map {
                HiringStageView(
                    stage = it[hiringStageRecord.stage]!!,
                    note = it[hiringStageRecord.note]!!,
                    result = it[hiringStageRecord.result],
                    recordedAt = it[hiringStageRecord.recordedAt]!!,
                )
            }
    }

    fun exists(
        memberId: Long,
        jobSummaryId: Long,
    ): Boolean =
        queryFactory
            .selectOne()
            .from(memberJobSummary)
            .where(
                memberJobSummary.memberId.eq(memberId),
                memberJobSummary.jobSummaryId.eq(jobSummaryId),
                saveTypeCondition(null),
            ).fetchFirst() != null

    fun findSavedStatesByJobSummaryIds(
        memberId: Long,
        jobSummaryIds: Set<Long>,
    ): Map<Long, JobSummarySavedStateView> {
        if (jobSummaryIds.isEmpty()) return emptyMap()

        return queryFactory
            .select(
                memberJobSummary.id,
                memberJobSummary.jobSummaryId,
                memberJobSummary.saveType,
                memberJobSummary.rating,
            ).from(memberJobSummary)
            .where(
                memberJobSummary.memberId.eq(memberId),
                memberJobSummary.jobSummaryId.`in`(jobSummaryIds),
            ).fetch()
            .associate { tuple ->
                val jobSummaryId = tuple[memberJobSummary.jobSummaryId]!!
                jobSummaryId to
                    JobSummarySavedStateView(
                        jobSummaryId = jobSummaryId,
                        memberJobSummaryId = tuple[memberJobSummary.id]!!,
                        saveType = tuple[memberJobSummary.saveType]!!,
                        rating = tuple[memberJobSummary.rating],
                    )
            }
    }

    fun findRatedTotals(memberId: Long): Map<Long, Int> =
        queryFactory
            .select(memberJobSummary.jobSummaryId, memberJobSummary.rating.total)
            .from(memberJobSummary)
            .where(memberJobSummary.memberId.eq(memberId), memberJobSummary.rating.total.isNotNull)
            .fetch()
            .associate { it[memberJobSummary.jobSummaryId]!! to it[memberJobSummary.rating.total]!!.toInt() }

    fun countSavedByJobSummaryIds(jobSummaryIds: Set<Long>): Map<Long, Long> {
        if (jobSummaryIds.isEmpty()) return emptyMap()

        return queryFactory
            .select(
                memberJobSummary.jobSummaryId,
                memberJobSummary.id.count(),
            ).from(memberJobSummary)
            .where(
                memberJobSummary.jobSummaryId.`in`(jobSummaryIds),
                memberJobSummary.saveType.ne(MemberJobSummarySaveType.UNSAVED),
            ).groupBy(memberJobSummary.jobSummaryId)
            .fetch()
            .associate { tuple ->
                val jobSummaryId = tuple[memberJobSummary.jobSummaryId]!!
                val count = tuple[memberJobSummary.id.count()] ?: 0L
                jobSummaryId to count
            }
    }

    fun findCoverLetters(
        memberId: Long,
        jobSummaryId: Long,
    ): List<CoverLetterView> {
        val memberJobSummaryId =
            queryFactory
                .select(memberJobSummary.id)
                .from(memberJobSummary)
                .where(
                    memberJobSummary.memberId.eq(memberId),
                    memberJobSummary.jobSummaryId.eq(jobSummaryId),
                ).fetchOne()
                ?: throw NoSuchElementException(
                    "MemberJobSummary not found (memberId=$memberId, jobSummaryId=$jobSummaryId)",
                )

        return queryFactory
            .select(
                coverLetter.id,
                coverLetter.question,
                coverLetter.content,
                coverLetter.sortOrder,
            ).from(coverLetter)
            .where(coverLetter.memberJobSummaryId.eq(memberJobSummaryId))
            .orderBy(coverLetter.sortOrder.asc())
            .fetch()
            .map {
                CoverLetterView(
                    id = it[coverLetter.id]!!,
                    question = it[coverLetter.question]!!,
                    content = it[coverLetter.content]!!,
                    sortOrder = it[coverLetter.sortOrder]!!,
                )
            }
    }

    /** 상태를 고르지 않으면 저장을 해제했거나 평점만 매긴 공고를 뺌 */
    private fun saveTypeCondition(saveType: MemberJobSummarySaveType?): BooleanExpression =
        saveType?.let { memberJobSummary.saveType.eq(it) }
            ?: memberJobSummary.saveType.ne(MemberJobSummarySaveType.UNSAVED)

    private fun buildBrandNameCondition(brandName: String?): BooleanExpression? {
        val normalized =
            brandName
                ?.trim()
                ?.replace(" ", "")
                ?.takeIf { it.isNotEmpty() }
                ?: return null

        val normalizedField =
            Expressions.stringTemplate(
                "replace(lower({0}), ' ', '')",
                memberJobSummary.brandName,
            )

        return normalizedField.contains(normalized.lowercase())
    }
}
