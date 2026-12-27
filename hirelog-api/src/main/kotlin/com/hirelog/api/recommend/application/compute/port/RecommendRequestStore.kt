package com.hirelog.api.recommend.application.compute.port

import com.hirelog.api.recommend.application.compute.ComputeProgress
import com.hirelog.api.recommend.application.compute.RecommendRequest
import java.time.LocalDateTime

/** 시각은 모두 DB 의 한국 시각. 수집기(Python)가 같은 표에 직접 씀 */
interface RecommendRequestStore {
    fun find(memberId: Long): RecommendRequest?

    /** 기다리거나 계산 중인 요청이 있으면 그대로 둠 */
    fun add(
        memberId: Long,
        rankedBefore: LocalDateTime?,
    )

    /** 커리어 파일의 모델로 글을 읽은 활성 공고 수 */
    fun findProgress(memberId: Long): ComputeProgress

    /** 끝났지만 아직 알리지 않은 요청 하나를 잠그고 읽음 */
    fun lockNextUnnotified(): RecommendRequest?

    fun markNotified(memberId: Long)

    /** 수집기가 꺼져 처리되지 않는 요청이 있는지 */
    fun hasDelayed(): Boolean
}
