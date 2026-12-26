package com.hirelog.api.job.application.summary.port

import com.hirelog.api.job.domain.model.JobSummary

/**
 * JobSummary Command Port
 *
 * 책임:
 * - 완성된 JobSummary 영속화
 * - 저장소 / 색인 전략을 알지 않는다
 *
 * 설계 원칙:
 * - 생성 로직 ❌
 * - 정책 판단 ❌
 * - 영속화만 담당
 */
interface JobSummaryCommand {
    /**
     * JobSummary 저장
     *
     * @return 저장된 JobSummary
     */
    fun save(summary: JobSummary): JobSummary

    /**
     * JobSummary 상태 변경 후 저장
     *
     * 용도:
     * - 활성화/비활성화 상태 변경
     */
    fun update(summary: JobSummary)

    /**
     * ID로 JobSummary 조회 (상태 변경용)
     *
     * @return JobSummary (없으면 null)
     */
    fun findById(id: Long): JobSummary?

    /**
     * Snapshot ID濡?활성 JobSummary 조회
     *
     * 용도:
     * - post-llm 재시도/중복 처리 시 idempotent 보장
     */
    fun findByJobSnapshotId(jobSnapshotId: Long): JobSummary?

    fun findAllByIds(ids: List<Long>): List<JobSummary>

    /**
     * 전체 재인덱싱용 커서 기반 조회
     *
     * @param lastId 마지막으로 처리한 ID (0이면 처음부터)
     * @param size 조회할 건수
     */
    fun findAllForReindex(
        lastId: Long,
        size: Int,
    ): List<JobSummary>
}
