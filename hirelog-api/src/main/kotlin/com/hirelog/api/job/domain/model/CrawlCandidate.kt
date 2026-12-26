package com.hirelog.api.job.domain.model

import com.hirelog.api.common.infra.jpa.entity.BaseEntity
import com.hirelog.api.job.domain.type.CrawlCandidateStatus
import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes

/**
 * CrawlCandidate
 *
 * 역할:
 * - 외부 수집기(Python)가 발견한 공고 URL 후보
 * - 스케줄러가 상세 원본이 채워진 PENDING 건을 LLM 없이 공고로 저장
 *
 * 정책:
 * - url UNIQUE (DB 최종 방어선, Python INSERT 는 ON CONFLICT DO NOTHING)
 * - SUBMITTED 이후 자동 재저장 없음
 */
@Entity
@Table(name = "crawl_candidate")
class CrawlCandidate protected constructor(

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0L,

    @Column(name = "url", nullable = false, updatable = false, length = 1000)
    val url: String,

    @Column(name = "platform", nullable = false, updatable = false, length = 30)
    val platform: String,

    // 하류 컬럼(brand.name 100, command_position_name 255)보다 길면 투입 단계에서 실패한다
    @Column(name = "brand_name", nullable = false, updatable = false, length = 100)
    val brandName: String,

    @Column(name = "position_name", nullable = false, updatable = false, length = 255)
    val positionName: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    var status: CrawlCandidateStatus = CrawlCandidateStatus.PENDING,

    @Column(name = "attempt_count", nullable = false)
    var attemptCount: Int = 0,

    @Column(name = "last_error", length = 500)
    var lastError: String? = null,

    // 수집기(Python)만 쓰는 값. 여기서는 읽기만 함
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "detail", columnDefinition = "jsonb", updatable = false)
    val detail: Map<String, Any?>? = null,

    // 수집기(Python)의 FilterReason 값. 여기서는 읽기만 함
    @Column(name = "filter_reason", length = 50, updatable = false)
    val filterReason: String? = null
) : BaseEntity() {

    companion object {
        // 이만큼 이어서 실패하면 장애로 알리고 재시도 간격을 늘림
        const val ALERT_ATTEMPTS = 3
        private const val MAX_ERROR_LENGTH = 500

        fun create(
            url: String,
            platform: String,
            brandName: String,
            positionName: String,
            detail: Map<String, Any?>? = null
        ): CrawlCandidate {
            require(url.isNotBlank()) { "url must not be blank" }
            require(platform.isNotBlank()) { "platform must not be blank" }
            require(brandName.isNotBlank()) { "brandName must not be blank" }
            require(positionName.isNotBlank()) { "positionName must not be blank" }

            return CrawlCandidate(
                url = url,
                platform = platform,
                brandName = brandName,
                positionName = positionName,
                detail = detail
            )
        }
    }

    fun markSubmitted() {
        require(status == CrawlCandidateStatus.PENDING) {
            "Invalid state transition: $status -> SUBMITTED"
        }
        status = CrawlCandidateStatus.SUBMITTED
    }

    fun markDuplicate() {
        require(status == CrawlCandidateStatus.PENDING) {
            "Invalid state transition: $status -> DUPLICATE"
        }
        status = CrawlCandidateStatus.DUPLICATE
    }

    /**
     * 투입 실패 기록
     *
     * 규칙:
     * - PENDING 상태에서만 가능
     * - 포기하지 않고 PENDING 유지. 공고를 잃지 않게 다음에 다시 저장
     */
    fun recordFailure(message: String?) {
        require(status == CrawlCandidateStatus.PENDING) {
            "Invalid state transition: $status -> failure"
        }
        attemptCount++
        lastError = message?.take(MAX_ERROR_LENGTH)
    }

    fun needsAlert(): Boolean = attemptCount >= ALERT_ATTEMPTS
}
