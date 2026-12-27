package com.hirelog.api.relation.application.memberjobsummary

import com.hirelog.api.relation.domain.model.MemberJobSummary

/**
 * MemberJobSummary Command (Write Port)
 *
 * 책임:
 * - MemberJobSummary Aggregate 조회
 * - 변경된 Aggregate 영속화
 *
 * 규칙:
 * - Entity 반환 허용
 * - View / Projection 반환 금지
 */
interface MemberJobSummaryCommand {
    /**
     * member + jobSummary 기준 Aggregate 조회
     *
     * - Write 전용
     * - 상태 변경, stage 변경에 사용
     */
    fun findEntityByMemberIdAndJobSummaryId(
        memberId: Long,
        jobSummaryId: Long,
    ): MemberJobSummary?

    /** 같은 행을 함께 바꾸는 요청을 줄 세움 */
    fun findEntityForUpdate(
        memberId: Long,
        jobSummaryId: Long,
    ): MemberJobSummary?

    /** 행이 없으면 저장 해제 상태로 만듦. 없는 공고면 만들지 않음 */
    fun insertUnsavedIfAbsent(
        memberId: Long,
        jobSummaryId: Long,
    )

    /**
     * Aggregate 저장
     */
    fun save(memberJobSummary: MemberJobSummary)

    /** 이 공고를 저장한 모든 회원의 직무 이름 사본을 바꿈 */
    fun updatePosition(
        jobSummaryId: Long,
        positionName: String,
        positionCategoryName: String,
    )
}
