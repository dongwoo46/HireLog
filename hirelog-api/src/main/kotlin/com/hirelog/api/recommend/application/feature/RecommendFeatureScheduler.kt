package com.hirelog.api.recommend.application.feature

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.convertValue
import com.hirelog.api.common.logging.describeWithoutMessage
import com.hirelog.api.common.logging.log
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.application.PipelineRunWriteService
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.PipelineRunStatus
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * 매시 30분에 추천 재료를 계산. 수집기(Python)가 40분에 읽음
 *
 * 배포 중 두 인스턴스가 함께 돌아도 같은 값을 공고 번호 순서로 써서 어긋나거나 서로 막지 않음
 */
@Component
class RecommendFeatureScheduler(
    private val service: RecommendFeatureService,
    private val runs: PipelineRunWriteService,
    private val incidents: IncidentWriteService,
    private val objectMapper: ObjectMapper,
) {
    @Scheduled(cron = "0 30 * * * *")
    fun refresh() {
        val runId = runs.start(PipelineRun.RECOMMEND_FEATURE)
        // 종류를 가리지 않고 받음. 실행을 «실행 중» 으로 남기지 않는 마지막 자리
        runCatching { service.refresh() }
            .onSuccess { result ->
                val status = if (result.hasOnlyFailures()) PipelineRunStatus.FAILED else PipelineRunStatus.SUCCEEDED
                runs.finish(runId, status, objectMapper.convertValue(result))
                report(result)
            }.onFailure { fail(runId, it) }
    }

    private fun report(result: FeatureRefresh) {
        if (result.brokenCompanies == 0 && result.failedMembers == 0) {
            incidents.resolveAutomatically(IncidentKind.RECOMMEND_FEATURE_FAILED)
            return
        }
        val scope = if (result.hasOnlyFailures()) "하나도" else "일부"
        incidents.raise(
            IncidentKind.RECOMMEND_FEATURE_FAILED,
            "추천에 쓸 값을 $scope 계산하지 못했어요. 회사 ${result.brokenCompanies}곳, 회원 ${result.failedMembers}명.",
            mapOf("brokenCompanies" to result.brokenCompanies, "failedMembers" to result.failedMembers),
        )
    }

    // 메시지에는 접속 정보나 SQL 이 실릴 수 있어 종류만 남김
    private fun fail(
        runId: Long,
        cause: Throwable,
    ) {
        val error = mapOf("error" to cause.javaClass.simpleName)
        log.error("[RECOMMEND_FEATURE_FAILED] runId={}, cause={}", runId, cause.describeWithoutMessage())
        runs.finish(runId, PipelineRunStatus.FAILED, error)
        incidents.raise(IncidentKind.RECOMMEND_FEATURE_FAILED, "추천에 쓸 공고와 회사 값을 계산하지 못했어요.", error)
    }
}
