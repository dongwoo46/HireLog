package com.hirelog.api.recommend.application.compute

import com.fasterxml.jackson.annotation.JsonProperty
import java.time.LocalDateTime

/** 수집기의 compute_request.py 와 같은 값 */
enum class RecommendRequestStatus {
    WAITING,
    RUNNING,
    SUCCEEDED,
    FAILED,
    ;

    val isActive: Boolean
        get() = this == WAITING || this == RUNNING
}

data class RecommendRequest(
    val memberId: Long,
    val status: RecommendRequestStatus,
    val requestedAt: LocalDateTime,
    val finishedAt: LocalDateTime?,
    /** 누를 때의 마지막 점수 시각. 점수가 없었으면 null */
    val rankedBefore: LocalDateTime?,
    val isDelayed: Boolean,
)

/** 글을 읽은 공고 수와 전체 공고 수 */
data class ComputeProgress(
    val done: Int,
    val total: Int,
)

/** «지금 계산» 의 상태. 본인에게만 응답 */
data class RecommendComputeView(
    /** 커리어 파일이 없으면 계산할 수 없음 */
    @get:JsonProperty("hasProfile")
    val hasProfile: Boolean,
    /** 누른 적이 없으면 null */
    val status: RecommendRequestStatus? = null,
    val requestedAt: LocalDateTime? = null,
    val finishedAt: LocalDateTime? = null,
    /** 오래 기다려도 처리되지 않음 */
    @get:JsonProperty("isDelayed")
    val isDelayed: Boolean = false,
    /** 누른 뒤 순위가 바뀌었는지 */
    @get:JsonProperty("isChanged")
    val isChanged: Boolean = false,
    /** 지금 순위의 시각. 목록의 ranking.rankedUntil 과 다르면 목록이 옛 순위 */
    val rankedUntil: LocalDateTime? = null,
    /** 계산 중일 때만 */
    val progress: ComputeProgress? = null,
)
