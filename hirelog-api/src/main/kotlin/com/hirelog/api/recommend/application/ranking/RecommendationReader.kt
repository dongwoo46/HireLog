package com.hirelog.api.recommend.application.ranking

import com.hirelog.api.incident.application.port.PipelineRunQuery
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.recommend.application.ranking.port.RecommendationStore
import com.hirelog.api.recommend.domain.RecommendWeights
import com.hirelog.api.recommend.domain.RecommendationBoard
import org.springframework.stereotype.Component
import java.time.LocalDateTime

/** 저장된 점수로 순위표를 만듦. 모델을 부르지 않음 */
@Component
class RecommendationReader(
    private val store: RecommendationStore,
    private val runQuery: PipelineRunQuery,
) {
    fun findLatestTime(memberId: Long): LocalDateTime? = store.findLatestTime(memberId)

    fun findWeights(memberId: Long): RecommendWeights = store.findWeights(memberId) ?: RecommendWeights.DEFAULT

    /** 지금의 점수와 비중 */
    fun readLatest(memberId: Long): RecommendationBoard = read(memberId, findLatestTime(memberId), findWeights(memberId))

    /** 목록을 이어 읽을 때 첫 쪽과 같은 순위표를 다시 만듦 */
    fun read(
        memberId: Long,
        asOf: LocalDateTime?,
        weights: RecommendWeights,
    ): RecommendationBoard = RecommendationBoard(asOf, weights, asOf?.let { store.findScores(memberId, it) }.orEmpty())

    fun readView(
        memberId: Long,
        jobSummaryId: Long,
    ): RecommendationView? = readViews(memberId, readLatest(memberId), listOf(jobSummaryId))[jobSummaryId]

    /** 화면에 보일 공고의 추천 단계와 이유. 아직 계산하지 않은 공고는 없음 */
    fun readViews(
        memberId: Long,
        board: RecommendationBoard,
        jobSummaryIds: Collection<Long>,
    ): Map<Long, RecommendationView> {
        val postings = jobSummaryIds.mapNotNull(board::find)
        if (board.asOf == null || postings.isEmpty()) return emptyMap()
        val reasons = store.findReasons(memberId, board.asOf, postings.map { it.jobSummaryId })
        return postings
            .mapNotNull { posting ->
                reasons[posting.jobSummaryId]?.let { posting.jobSummaryId to RecommendationView.of(board, posting, it) }
            }.toMap()
    }

    /**
     * 순위를 마지막으로 확인한 시각
     *
     * 바뀐 점수가 없는 회차는 새 행을 남기지 않아 asOf 만으로는 계산이 멈춘 것과 가릴 수 없음
     */
    fun findCheckedTime(asOf: LocalDateTime?): LocalDateTime? =
        asOf?.let { maxOf(it, runQuery.findLastSucceeded(PipelineRun.RECOMMEND_SCORE)?.finishedAt ?: it) }
}
