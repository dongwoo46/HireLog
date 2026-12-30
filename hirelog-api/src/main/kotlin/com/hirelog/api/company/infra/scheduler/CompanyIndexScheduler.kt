package com.hirelog.api.company.infra.scheduler

import com.hirelog.api.common.logging.log
import com.hirelog.api.company.application.CompanyIndexService
import org.springframework.context.SmartLifecycle
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * 회사 색인 갱신
 *
 * 회사 테이블을 쓰는 쪽이 다른 프로세스(수집기)라 저장 시점 색인 불가. 전체를 다시 넣어 여러 서버가 함께 돌아도 결과 같음
 */
@Component
class CompanyIndexScheduler(
    private val service: CompanyIndexService,
) : SmartLifecycle {
    private var started = false

    companion object {
        private const val INTERVAL_MILLIS = 300_000L
    }

    @Scheduled(initialDelay = INTERVAL_MILLIS, fixedDelay = INTERVAL_MILLIS)
    fun sync() {
        runCatching { service.syncAll() }
            .onFailure { log.error("[COMPANY_INDEX_SYNC_FAILED]", it) }
    }

    // 첫 색인 전에 요청을 받으면 색인이 없어 목록이 오류
    override fun start() {
        sync()
        started = true
    }

    override fun stop() {
        started = false
    }

    override fun isRunning(): Boolean = started

    // 웹 서버가 요청을 받기 전 단계
    override fun getPhase(): Int = 0
}
