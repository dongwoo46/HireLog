package com.hirelog.api.relation.infra.persistence.jpa.repository

import com.hirelog.api.relation.domain.model.MemberJobSummary
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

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
