package com.hirelog.api.company.infra.scheduler

import com.hirelog.api.common.logging.log
import com.hirelog.api.company.application.CompanyIndexService
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.SmartLifecycle
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * 회사 색인 갱신
 *
 * 회사 테이블을 쓰는 쪽이 다른 프로세스(수집기)라 저장 시점 색인 불가. 전체를 다시 넣어 여러 서버가 함께 돌아도 결과 같음
 */
@Component
class CompanyIndexScheduler(
    private val service: CompanyIndexService,
    private val interval: Duration,
) : SmartLifecycle {
    @Autowired
    constructor(service: CompanyIndexService) : this(service, INTERVAL)

    // 공용 @Scheduled 스레드는 1개. 멈춘 검색 서버를 기다리며 다른 주기 작업을 막지 않게 따로 둠
    private var executor: ScheduledExecutorService? = null

    companion object {
        private val INTERVAL = Duration.ofMinutes(5)
    }

    fun sync() {
        runCatching { service.syncAll() }
            .onFailure { log.error("[COMPANY_INDEX_SYNC_FAILED]", it) }
    }

    // 첫 색인 전에 요청을 받으면 색인이 없어 목록이 오류
    override fun start() {
        sync()
        executor =
            Executors.newSingleThreadScheduledExecutor { Thread(it, "company-index").apply { isDaemon = true } }.apply {
                scheduleWithFixedDelay(::sync, interval.toMillis(), interval.toMillis(), TimeUnit.MILLISECONDS)
            }
    }

    override fun stop() {
        executor?.shutdown()
        executor = null
    }

    override fun isRunning(): Boolean = executor != null

    // 웹 서버가 요청을 받기 전 단계
    override fun getPhase(): Int = 0
}
