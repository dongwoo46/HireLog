package com.hirelog.api.relation.application.memberjobsummary.port

interface RatingQueueQuery {
    /** 이어서 평가하기에서 이미 매긴 공고 수 */
    fun countFirstRound(memberId: Long): Int

    /** 모집 중이고 이 회원이 평점을 매기지 않은 공고. 직무와 연차가 번갈아 나오고 순서는 날마다 바뀜 */
    fun findUnrated(
        memberId: Long,
        limit: Int,
    ): List<Long>
}
