package com.hirelog.api.job.application.summary

import com.hirelog.api.common.exception.InvalidCursorException
import com.hirelog.api.job.application.summary.port.JobSearchPort
import com.hirelog.api.job.application.summary.query.JobSummarySearchItem
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchResult
import com.hirelog.api.job.application.summary.query.PostingIdFilter
import com.hirelog.api.job.application.summary.query.RankingView
import com.hirelog.api.job.application.summary.query.SearchCursor
import com.hirelog.api.job.domain.type.PostingStatus
import com.hirelog.api.recommend.application.ranking.RecommendationReader
import com.hirelog.api.recommend.domain.RankKey
import com.hirelog.api.recommend.domain.RecommendationBoard
import org.springframework.stereotype.Component

/**
 * 추천순 목록
 *
 * 조건에 맞는 번호를 검색에서 모두 받아 저장된 점수로 줄 세움. 커서에 첫 쪽의 시각과 비중을 담아,
 * 내리는 동안 점수나 비중이 바뀌어도 같은 순위로 이어 읽음
 */
@Component
class RecommendedPostingReader(
    private val searchPort: JobSearchPort,
    private val reader: RecommendationReader,
    private val cardReader: JobCardReader,
) {
    fun search(
        query: JobSummarySearchQuery,
        memberId: Long,
    ): JobSummarySearchResult {
        val cursor = query.cursor?.let { decode(it, query) }
        val board = if (cursor == null) reader.readLatest(memberId) else reader.read(memberId, cursor.computedUntil, cursor.weights)
        val keys =
            searchPort
                .findIds(query.copy(postingStatus = PostingStatus.OPEN, cursor = null))
                .filter { query.recommendLevels.isEmpty() || board.levelOf(it) in query.recommendLevels }
                .map { board.keyOf(it, query.recommendCategory) }
                .filter { cursor == null || it < cursor.key }
                .sortedDescending()
        val page = keys.take(query.size)
        val hasNext = keys.size > page.size
        return JobSummarySearchResult(
            items = cardReader.attach(findItems(page), memberId, board),
            size = page.size,
            hasNext = hasNext,
            nextCursor = if (hasNext) encode(board, query, page.last()) else null,
            ranking =
                RankingView(
                    computedAt = reader.findCheckedTime(board.asOf),
                    rankedUntil = board.asOf,
                    isOutdated = cursor != null && reader.isOutdated(memberId, board),
                    ratingCount = board.taste?.ratingCount ?: 0,
                ),
        )
    }

    private fun findItems(page: List<RankKey>): List<JobSummarySearchItem> {
        if (page.isEmpty()) return emptyList()
        val order = page.withIndex().associate { (index, key) -> key.jobSummaryId to index }
        val found = searchPort.search(JobSummarySearchQuery(size = page.size, postingIds = PostingIdFilter(include = order.keys)))
        return found.items.sortedBy { order[it.id] }
    }

    private fun decode(
        encoded: String,
        query: JobSummarySearchQuery,
    ): SearchCursor.Recommended {
        val cursor = SearchCursor.decode(encoded) as? SearchCursor.Recommended
        if (cursor == null || cursor.category != query.recommendCategory) {
            throw InvalidCursorException("Cursor does not belong to this recommendation order")
        }
        return cursor
    }

    private fun encode(
        board: RecommendationBoard,
        query: JobSummarySearchQuery,
        last: RankKey,
    ): String = SearchCursor.encode(SearchCursor.Recommended(board.asOf?.toString(), board.weights.values, query.recommendCategory, last))
}
