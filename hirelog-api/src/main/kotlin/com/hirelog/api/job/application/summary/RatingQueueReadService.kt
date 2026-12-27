package com.hirelog.api.job.application.summary

import com.hirelog.api.job.application.summary.port.JobSearchPort
import com.hirelog.api.job.application.summary.query.JobSummarySearchItem
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.PostingIdFilter
import com.hirelog.api.relation.application.memberjobsummary.port.RatingQueueQuery
import org.springframework.stereotype.Service

data class RatingQueueView(
    val target: Int,
    /** 지금까지 매긴 수 */
    val rated: Int,
    val items: List<JobSummarySearchItem>,
)

/** 처음에 이어서 평가할 공고 */
@Service
class RatingQueueReadService(
    private val queueQuery: RatingQueueQuery,
    private val searchPort: JobSearchPort,
    private val cardReader: JobCardReader,
) {
    companion object {
        // 처음에 30~50건을 몰아서 평가하기로 정함(design.md 1절)
        const val TARGET = 40
    }

    fun get(memberId: Long): RatingQueueView {
        val rated = queueQuery.countFirstRound(memberId)
        val left = TARGET - rated
        val ids = if (left > 0) queueQuery.findUnrated(memberId, left) else emptyList()
        if (ids.isEmpty()) return RatingQueueView(TARGET, rated, emptyList())

        val order = ids.withIndex().associate { (index, id) -> id to index }
        val found = searchPort.search(JobSummarySearchQuery(size = ids.size, postingIds = PostingIdFilter(include = ids.toSet())))
        // 추천 단계를 보고 별점을 따라 매기지 않게 숨김
        return RatingQueueView(TARGET, rated, cardReader.attach(found.items.sortedBy { order[it.id] }, memberId, board = null))
    }
}
