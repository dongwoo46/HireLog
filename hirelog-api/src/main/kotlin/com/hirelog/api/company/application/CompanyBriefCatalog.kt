package com.hirelog.api.company.application

import com.hirelog.api.company.application.port.CompanyInfoQuery
import com.hirelog.api.company.application.view.CompanyBriefView
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicReference

/**
 * 회사 전체의 값 보관. 회사 조건 검색 전용
 *
 * 원본 조회와 해석 실측: 1,000곳 311ms, 3,000곳 910ms (회사당 원본 10KB, 2026-12-27)
 * 쓰는 쪽이 다른 프로세스(수집기)라 저장 시점 무효화 불가, 시간 만료만 적용
 */
@Component
class CompanyBriefCatalog(
    private val companyQuery: CompanyInfoQuery,
    private val briefReader: CompanyBriefReader,
    private val nanoTime: () -> Long,
) {
    @Autowired
    constructor(companyQuery: CompanyInfoQuery, briefReader: CompanyBriefReader) : this(companyQuery, briefReader, System::nanoTime)

    companion object {
        private val KEEP_NANOS = Duration.ofMinutes(10).toNanos()
    }

    private class Loaded(
        val companies: List<CompanyBriefView>,
        val at: Long,
    )

    private val loading = AtomicReference<FutureTask<List<CompanyBriefView>>?>()

    @Volatile
    private var loaded: Loaded? = null

    fun read(): List<CompanyBriefView> = fresh() ?: loadTogether()

    // 잠금 대신 읽기 하나를 공유: DB 장애 때 대기 요청이 차례로 30초씩 다시 읽는 줄서기 방지
    private fun loadTogether(): List<CompanyBriefView> {
        val mine = FutureTask { fresh() ?: load() }
        val running =
            loading.compareAndExchange(null, mine) ?: mine.also {
                it.run()
                loading.set(null)
            }
        return try {
            running.get()
        } catch (failed: ExecutionException) {
            throw failed.cause ?: failed
        }
    }

    private fun fresh(): List<CompanyBriefView>? = loaded?.takeIf { nanoTime() - it.at < KEEP_NANOS }?.companies

    // 읽기 시작 시각 기준: 읽는 동안 바뀐 값의 반영 지연도 10분 이내
    private fun load(): List<CompanyBriefView> {
        val startedAt = nanoTime()
        val companies = companyQuery.findAll().map(briefReader::read)
        // 빈 결과는 미보관: 첫 수집 직후 10분간 검색 0건 방지
        if (companies.isNotEmpty()) loaded = Loaded(companies, startedAt)
        return companies
    }
}
