package com.hirelog.api.job.infra.persistence.opensearch

import com.hirelog.api.common.logging.log
import org.springframework.context.SmartLifecycle
import org.springframework.stereotype.Component

/**
 * JobSummary OpenSearch 인덱스 초기화
 *
 * 실행 시점:
 * - 모든 빈 초기화 이후, Kafka 소비자보다 먼저
 * - 소비자가 먼저 색인하면 새 필드의 자료형이 추측으로 굳어 매핑을 더할 수 없음
 *
 * 멱등성:
 * - 인덱스가 이미 존재하면 생성하지 않음
 * - 마감 여부는 값이 없는 문서에만 채움
 * - 다중 인스턴스 동시 시작 시에도 안전
 */
@Component
class JobSummaryIndexInitializer(
    private val indexManager: JobSummaryIndexManager,
    private val postingFieldsBackfill: JobSummaryPostingFieldsBackfill,
) : SmartLifecycle {
    private var started = false

    // 앞 단계가 실패해도 다음 단계는 할 수 있어 따로 실행
    override fun start() {
        attempt("create index") { indexManager.createIndexIfNotExists() }
        attempt("add posting fields") { indexManager.addPostingFields() }
        attempt("fill posting fields") { postingFieldsBackfill.run() }
        started = true
    }

    // OpenSearch 가 안 돼도 다른 기능은 떠야 해서 기록만 남김
    private fun attempt(
        step: String,
        action: () -> Unit,
    ) {
        runCatching(action).onFailure { log.error("[OPENSEARCH_INDEX_INIT_FAILED] step={}", step, it) }
    }

    override fun stop() {
        started = false
    }

    override fun isRunning(): Boolean = started

    // Kafka 리스너 컨테이너는 가장 늦은 순서(Int.MAX_VALUE - 100)
    override fun getPhase(): Int = 0
}
