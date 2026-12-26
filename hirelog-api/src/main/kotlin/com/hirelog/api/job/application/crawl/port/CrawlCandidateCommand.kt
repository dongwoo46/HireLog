package com.hirelog.api.job.application.crawl.port

import com.hirelog.api.job.domain.model.CrawlCandidate

/**
 * CrawlCandidate Command Port
 */
interface CrawlCandidateCommand {

    fun save(candidate: CrawlCandidate): CrawlCandidate

    fun findById(id: Long): CrawlCandidate?

    /**
     * 상세 원본이 채워진 PENDING 후보 ID 목록 (오래된 순)
     */
    fun findPendingIds(limit: Int): List<Long>

    /**
     * 상세 원본이 채워진 PENDING 후보를 행 잠금으로 조회
     *
     * 규칙:
     * - 다른 인스턴스가 이미 잠근 행은 건너뛰고 null 반환 (SKIP LOCKED)
     * - 반드시 트랜잭션 안에서 호출
     */
    fun findPendingForSubmit(id: Long): CrawlCandidate?
}
