package com.hirelog.api.job.infra.persistence.jpa.repository

import com.hirelog.api.job.application.summary.view.JobSummaryAdminView
import com.hirelog.api.job.application.summary.view.JobSummaryDetailView
import com.hirelog.api.job.domain.model.QJobSummary
import com.hirelog.api.job.infra.persistence.jpa.projection.JobSummaryProjection
import com.querydsl.core.types.Projections
import com.querydsl.core.types.dsl.BooleanExpression
import com.querydsl.jpa.impl.JPAQueryFactory
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Repository

@Repository
class JobSummaryJpaQueryDslRepositoryImpl(
    private val queryFactory: JPAQueryFactory,
) : JobSummaryJpaQueryDslRepository {
    /**
     * JobSummary 조회 (Projection 기반)
     *
     * 설계 포인트:
     * - Entity(JobSummary)를 절대 생성하지 않는다
     * - 영속성 컨텍스트 / Lazy 로딩 / Dirty Checking 없음
     * - select 결과를 바로 Projection으로 받는다
     */
    override fun search(
        brandId: Long?,
        positionId: Long?,
        keyword: String?,
        pageable: Pageable,
    ): Page<JobSummaryProjection> {
        val q = QJobSummary.jobSummary
        val conditions = mutableListOf<BooleanExpression>()

        // 0️⃣ 활성화된 것만 조회 (필수)
        conditions += q.isActive.isTrue

        // 1️⃣ 검색 조건 구성
        brandId?.let { conditions += q.brandId.eq(it) }
        positionId?.let { conditions += q.positionId.eq(it) }
        keyword?.let {
            conditions +=
                q.summaryText
                    .containsIgnoreCase(it)
                    .or(q.brandName.containsIgnoreCase(it))
                    .or(q.positionName.containsIgnoreCase(it))
        }

        // 2️⃣ 조회 쿼리 (Projection)
        // - selectFrom ❌
        // - Projections.fields ⭕
        val content =
            queryFactory
                .select(
                    Projections.fields(
                        JobSummaryProjection::class.java,
                        // --- 식별자 ---
                        q.id.`as`("summaryId"),
                        q.jobSnapshotId.`as`("snapshotId"),
                        // --- 브랜드 ---
                        q.brandId,
                        q.brandName,
                        // --- 포지션 ---
                        q.positionId,
                        q.positionName,
                        // --- 브랜드 포지션 / 카테고리 ---
                        q.brandPositionId,
                        q.positionCategoryId,
                        q.positionCategoryName,
                        // --- 커리어 ---
                        q.careerType,
                        q.careerYears,
                        q.companyDomain.stringValue().`as`("companyDomain"),
                        q.companySize.stringValue().`as`("companySize"),
                        // --- 요약 결과 ---
                        q.summaryText.`as`("summary"),
                        q.responsibilities,
                        q.requiredQualifications,
                        q.preferredQualifications,
                        q.techStack,
                    ),
                ).from(q)
                .where(*conditions.toTypedArray())
                .offset(pageable.offset)
                .limit(pageable.pageSize.toLong())
                .fetch()

        // ----------------------------------------
        // 3️⃣ 전체 개수 조회 (count)
        // - Projection과 무관
        // ----------------------------------------
        val total =
            queryFactory
                .select(q.count())
                .from(q)
                .where(*conditions.toTypedArray())
                .fetchOne() ?: 0L

        return PageImpl(content, pageable, total)
    }

    /**
     * JobSummary 상세 조회 (Projection 기반)
     *
     * 설계:
     * - Entity 생성 없이 필요한 필드만 select
     * - Embedded(Insight) 필드 flat으로 매핑
     * - 활성화된 것만 조회
     * - reviews는 포함하지 않음 (Adapter에서 별도 조회 후 copy)
     */
    override fun findDetailById(jobSummaryId: Long): JobSummaryDetailView? {
        val q = QJobSummary.jobSummary

        return queryFactory
            .select(
                Projections.fields(
                    JobSummaryDetailView::class.java,
                    // 식별자
                    q.id.`as`("summaryId"),
                    q.jobSnapshotId.`as`("snapshotId"),
                    // 브랜드
                    q.brandId,
                    q.brandName,
                    q.companyId,
                    q.companyName,
                    // 포지션
                    q.positionId,
                    q.positionName,
                    q.brandPositionId,
                    q.brandPositionName,
                    q.positionCategoryId,
                    q.positionCategoryName,
                    // 경력
                    q.careerType,
                    q.careerYears,
                    q.companyDomain.stringValue().`as`("companyDomain"),
                    q.companySize.stringValue().`as`("companySize"),
                    // JD 요약
                    q.summaryText,
                    q.responsibilities,
                    q.requiredQualifications,
                    q.preferredQualifications,
                    q.techStack,
                    q.recruitmentProcess,
                    q.benefits,
                    q.additionalInfo,
                    q.closedDate,
                    q.postingStatus,
                    q.contentChangedAt,
                    // Insight (flat)
                    q.insight.idealCandidate,
                    q.insight.mustHaveSignals,
                    q.insight.preparationFocus,
                    q.insight.transferableStrengthsAndGapPlan,
                    q.insight.proofPointsAndMetrics,
                    q.insight.storyAngles,
                    q.insight.keyChallenges,
                    q.insight.technicalContext,
                    q.insight.questionsToAsk,
                    q.insight.considerations,
                    // 메타
                    q.sourceUrl,
                    q.isActive,
                    q.createdAt,
                ),
            ).from(q)
            .where(
                q.id.eq(jobSummaryId),
                q.isActive.isTrue,
            ).fetchOne()
    }

    /**
     * Admin 전용 상세 조회 - isActive 필터 없음
     */
    override fun findDetailByIdAdmin(jobSummaryId: Long): JobSummaryDetailView? {
        val q = QJobSummary.jobSummary

        return queryFactory
            .select(
                Projections.fields(
                    JobSummaryDetailView::class.java,
                    q.id.`as`("summaryId"),
                    q.jobSnapshotId.`as`("snapshotId"),
                    q.brandId,
                    q.brandName,
                    q.companyId,
                    q.companyName,
                    q.positionId,
                    q.positionName,
                    q.brandPositionId,
                    q.brandPositionName,
                    q.positionCategoryId,
                    q.positionCategoryName,
                    q.careerType,
                    q.careerYears,
                    q.companyDomain.stringValue().`as`("companyDomain"),
                    q.companySize.stringValue().`as`("companySize"),
                    q.summaryText,
                    q.responsibilities,
                    q.requiredQualifications,
                    q.preferredQualifications,
                    q.techStack,
                    q.recruitmentProcess,
                    q.benefits,
                    q.additionalInfo,
                    q.closedDate,
                    q.postingStatus,
                    q.contentChangedAt,
                    q.insight.idealCandidate,
                    q.insight.mustHaveSignals,
                    q.insight.preparationFocus,
                    q.insight.transferableStrengthsAndGapPlan,
                    q.insight.proofPointsAndMetrics,
                    q.insight.storyAngles,
                    q.insight.keyChallenges,
                    q.insight.technicalContext,
                    q.insight.questionsToAsk,
                    q.insight.considerations,
                    q.sourceUrl,
                    q.isActive,
                    q.createdAt,
                ),
            ).from(q)
            .where(q.id.eq(jobSummaryId))
            .fetchOne()
    }

    /**
     * Admin 전용 목록 조회 - isActive 필터 선택 가능 (null = 전체)
     */
    override fun searchAdmin(
        isActive: Boolean?,
        brandName: String?,
        pageable: Pageable,
    ): Page<JobSummaryAdminView> {
        val q = QJobSummary.jobSummary

        val conditions = mutableListOf<BooleanExpression>()

        when (isActive) {
            true -> q.isActive.isTrue
            false -> q.isActive.isFalse
            null -> null
        }?.let { conditions += it }

        brandName
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.let { conditions += q.brandName.containsIgnoreCase(it) }

        val content =
            queryFactory
                .select(
                    Projections.fields(
                        JobSummaryAdminView::class.java,
                        q.id.`as`("summaryId"),
                        q.brandId,
                        q.brandName,
                        q.positionId,
                        q.positionName,
                        q.positionCategoryName,
                        q.careerType,
                        q.careerYears,
                        q.isActive,
                        q.sourceUrl,
                        q.createdAt,
                    ),
                ).from(q)
                .where(*conditions.toTypedArray())
                .orderBy(q.createdAt.desc())
                .offset(pageable.offset)
                .limit(pageable.pageSize.toLong())
                .fetch()

        val total =
            queryFactory
                .select(q.count())
                .from(q)
                .where(*conditions.toTypedArray())
                .fetchOne() ?: 0L

        return PageImpl(content, pageable, total)
    }
}
