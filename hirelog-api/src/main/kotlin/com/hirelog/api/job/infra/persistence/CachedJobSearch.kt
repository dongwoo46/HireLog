package com.hirelog.api.job.infra.persistence

import com.github.benmanes.caffeine.cache.Caffeine
import com.github.benmanes.caffeine.cache.Ticker
import com.hirelog.api.job.application.summary.port.JobSearchPort
import com.hirelog.api.job.application.summary.query.JobSummarySearchQuery
import com.hirelog.api.job.application.summary.query.JobSummarySearchResult
import com.hirelog.api.job.application.summary.query.PostingIdFilter
import com.hirelog.api.job.infra.persistence.opensearch.JobSummaryOpenSearchQuery
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.annotation.Primary
import org.springframework.stereotype.Component
import java.time.Duration

// 색인 반영이 비동기라 쓰기 시점 무효화 불가. 새 공고와 비활성화가 늦게 보일 수 있는 상한
private const val TTL_SECONDS = 60L
private const val MAX_ENTRIES = 500L

/** 회원과 무관한 검색 결과만 잠깐 보관. 회원 값은 읽을 때마다 JobCardReader 가 붙임 */
@Primary
@Component
class CachedJobSearch(
    private val delegate: JobSearchPort,
    meterRegistry: MeterRegistry,
    ticker: Ticker,
) : JobSearchPort by delegate {
    @Autowired
    constructor(delegate: JobSummaryOpenSearchQuery, meterRegistry: MeterRegistry) :
        this(delegate, meterRegistry, Ticker.systemTicker())

    private val cache =
        Caffeine
            .newBuilder()
            .expireAfterWrite(Duration.ofSeconds(TTL_SECONDS))
            .maximumSize(MAX_ENTRIES)
            .ticker(ticker)
            .recordStats()
            .build<JobSummarySearchQuery, JobSummarySearchResult>()
            .also { CaffeineCacheMetrics.monitor(meterRegistry, it, "job-search") }

    override fun search(query: JobSummarySearchQuery): JobSummarySearchResult {
        // 번호 조건은 회원별이라 재사용이 거의 없음
        if (query.postingIds != PostingIdFilter()) return delegate.search(query)
        return cache.getIfPresent(query)
            ?: delegate.search(query).also { if (it.items.isNotEmpty()) cache.put(query, it) }
    }
}
