package com.hirelog.api.job.infra.persistence.opensearch

import com.hirelog.api.common.logging.log
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.domain.IncidentKind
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
 * - 마감 여부와 공고 조건은 색인 판이 낮은 문서에만 채움
 * - 다중 인스턴스 동시 시작 시에도 안전
 */
@Component
class JobSummaryIndexInitializer(
    private val indexManager: JobSummaryIndexManager,
    private val postingFieldsBackfill: JobSummaryPostingFieldsBackfill,
    private val incidentService: IncidentWriteService,
) : SmartLifecycle {
    private var started = false

    // 앞 단계가 실패해도 다음 단계는 할 수 있어 따로 실행
    override fun start() {
        val failedSteps =
            listOfNotNull(
                failedStep("create index") { indexManager.createIndexIfNotExists() },
                failedStep("add posting fields") { indexManager.addPostingFields() },
                failedStep("fill posting fields") { postingFieldsBackfill.run() },
            )
        // 장애 기록이 안 돼도 서버는 떠야 함
        runCatching { report(failedSteps) }
            .onFailure { log.error("[OPENSEARCH_INDEX_INIT_REPORT_FAILED] steps={}", failedSteps, it) }
        started = true
    }

    /** OpenSearch 가 안 돼도 다른 기능은 떠야 해서 멈추지 않음. 실패한 단계 이름을 돌려줌 */
    private fun failedStep(
        step: String,
        action: () -> Unit,
    ): String? =
        runCatching(action)
            .onFailure { log.error("[OPENSEARCH_INDEX_INIT_FAILED] step={}", step, it) }
            .fold(onSuccess = { null }, onFailure = { step })

    private fun report(failedSteps: List<String>) {
        if (failedSteps.isEmpty()) {
            incidentService.resolveAutomatically(IncidentKind.SEARCH_INDEX_INIT_FAILED)
            return
        }
        incidentService.raise(
            IncidentKind.SEARCH_INDEX_INIT_FAILED,
            "검색 색인을 준비하지 못했어요. 마감 필터가 틀릴 수 있어요. 서버를 다시 시작하면 다시 시도해요.",
            mapOf("steps" to failedSteps),
        )
    }

    override fun stop() {
        started = false
    }

    override fun isRunning(): Boolean = started

    // Kafka 리스너 컨테이너는 가장 늦은 순서(Int.MAX_VALUE - 100)
    override fun getPhase(): Int = 0
}
