package com.hirelog.api.job.infra.persistence.jpa.repository

import com.hirelog.api.job.domain.model.CrawlCandidate
import com.hirelog.api.job.domain.type.CrawlCandidateStatus
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.time.LocalDateTime

/**
 * 두 조회 모두 상세 원본이 채워진 행만 대상
 * 수집기가 상세를 채우기 전 행은 저장할 본문이 없음
 */
interface CrawlCandidateJpaRepository : JpaRepository<CrawlCandidate, Long> {
    fun findByUrl(url: String): CrawlCandidate?

    @Query(
        "select c.id from CrawlCandidate c where c.status = :status and c.detail is not null " +
            "and (c.attemptCount < :quickAttempts or c.updatedAt < :retryBefore) order by c.attemptCount, c.id",
    )
    fun findIdsToSubmit(
        @Param("status") status: CrawlCandidateStatus,
        @Param("quickAttempts") quickAttempts: Int,
        @Param("retryBefore") retryBefore: LocalDateTime,
        pageable: Pageable,
    ): List<Long>

    @Query(
        value =
            "SELECT * FROM crawl_candidate WHERE id = :id AND status = :status AND detail IS NOT NULL " +
                "FOR UPDATE SKIP LOCKED",
        nativeQuery = true,
    )
    fun findByIdAndStatusForUpdateSkipLocked(
        @Param("id") id: Long,
        @Param("status") status: String,
    ): CrawlCandidate?
}
