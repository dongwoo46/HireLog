package com.hirelog.api.job.infra.persistence.jpa.adapter

import com.hirelog.api.common.application.port.PagedResult
import com.hirelog.api.job.application.crawl.port.CrawlCandidateQuery
import com.hirelog.api.job.application.crawl.view.CrawlCandidateLog
import com.hirelog.api.job.application.crawl.view.CrawlCandidateResult
import com.hirelog.api.job.domain.model.QCrawlCandidate.crawlCandidate
import com.hirelog.api.job.domain.type.CrawlCandidateStatus
import com.querydsl.core.types.Projections
import com.querydsl.core.types.dsl.BooleanExpression
import com.querydsl.jpa.impl.JPAQueryFactory
import org.springframework.stereotype.Component

@Component
class CrawlCandidateJpaQueryAdapter(
    private val queryFactory: JPAQueryFactory
) : CrawlCandidateQuery {

    override fun findLogs(result: CrawlCandidateResult?, page: Int, size: Int): PagedResult<CrawlCandidateLog> {
        val condition = result?.let { conditionOf(it) }
        val items = queryFactory
            .select(
                Projections.constructor(
                    CrawlCandidateLog::class.java,
                    crawlCandidate.id,
                    crawlCandidate.url,
                    crawlCandidate.brandName,
                    crawlCandidate.positionName,
                    crawlCandidate.status,
                    crawlCandidate.attemptCount,
                    crawlCandidate.lastError,
                    crawlCandidate.filterReason,
                    crawlCandidate.updatedAt
                )
            )
            .from(crawlCandidate)
            .where(condition)
            .orderBy(crawlCandidate.updatedAt.desc(), crawlCandidate.id.desc())
            .offset(page.toLong() * size)
            .limit(size.toLong())
            .fetch()
        val total = queryFactory.select(crawlCandidate.count()).from(crawlCandidate).where(condition).fetchOne() ?: 0L
        return PagedResult.of(items, page, size, total)
    }

    // CrawlCandidateResult.of 와 같은 구분
    private fun conditionOf(result: CrawlCandidateResult): BooleanExpression {
        val unread = crawlCandidate.status.`in`(CrawlCandidateStatus.PENDING, CrawlCandidateStatus.BASELINE)
        return when (result) {
            CrawlCandidateResult.SAVED -> crawlCandidate.status.eq(CrawlCandidateStatus.SUBMITTED)
            CrawlCandidateResult.EXCLUDED -> crawlCandidate.status.eq(CrawlCandidateStatus.EXCLUDED)
            CrawlCandidateResult.DUPLICATE -> crawlCandidate.status.eq(CrawlCandidateStatus.DUPLICATE)
            CrawlCandidateResult.WAITING -> unread.and(crawlCandidate.attemptCount.eq(0))
            CrawlCandidateResult.FAILED ->
                crawlCandidate.status.eq(CrawlCandidateStatus.FAILED).or(unread.and(crawlCandidate.attemptCount.gt(0)))
        }
    }
}
