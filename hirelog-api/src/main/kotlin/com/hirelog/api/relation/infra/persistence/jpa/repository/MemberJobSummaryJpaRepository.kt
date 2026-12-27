package com.hirelog.api.relation.infra.persistence.jpa.repository

import com.hirelog.api.relation.domain.model.MemberJobSummary
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.LocalDateTime

/**
 * MemberJobSummary JPA Repository
 *
 * 책임:
 * - 사용자가 저장한 JD 요약 관계 조회
 * - 단순 영속성 접근만 담당
 */
interface MemberJobSummaryJpaRepository : JpaRepository<MemberJobSummary, Long> {
    fun findByMemberIdAndJobSummaryId(
        memberId: Long,
        jobSummaryId: Long,
    ): MemberJobSummary?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    fun findWithLockByMemberIdAndJobSummaryId(
        memberId: Long,
        jobSummaryId: Long,
    ): MemberJobSummary?

    // 별을 빠르게 두 번 누르면 두 요청이 모두 «행 없음» 을 봄
    @Modifying(flushAutomatically = true)
    @Query(
        value = """
            INSERT INTO member_job_summary (member_id, job_summary_id, brand_name, position_name, brand_position_name,
                                            position_category_name, career_type, company_domain, company_size,
                                            save_type, created_at, updated_at)
            SELECT :memberId, id, brand_name, position_name, brand_position_name,
                   position_category_name, career_type, company_domain, company_size, 'UNSAVED', :now, :now
              FROM job_summary WHERE id = :jobSummaryId
            ON CONFLICT (member_id, job_summary_id) DO NOTHING
        """,
        nativeQuery = true,
    )
    fun insertUnsavedIfAbsent(
        memberId: Long,
        jobSummaryId: Long,
        now: LocalDateTime,
    ): Int

    // 벌크 수정은 @UpdateTimestamp 를 거치지 않아 수정 시각은 그대로 둠. 회원이 바꾼 것이 아님
    @Modifying(flushAutomatically = true)
    @Query(
        "UPDATE MemberJobSummary m SET m.positionName = :positionName, m.positionCategoryName = :categoryName" +
            " WHERE m.jobSummaryId = :jobSummaryId",
    )
    fun updatePosition(
        jobSummaryId: Long,
        positionName: String,
        categoryName: String,
    ): Int
}
