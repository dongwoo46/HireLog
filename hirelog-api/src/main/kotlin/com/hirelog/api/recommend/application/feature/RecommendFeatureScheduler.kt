package com.hirelog.api.recommend.application.feature

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.convertValue
import com.hirelog.api.common.logging.log
import com.hirelog.api.incident.application.IncidentWriteService
import com.hirelog.api.incident.application.PipelineRunWriteService
import com.hirelog.api.incident.domain.IncidentKind
import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.PipelineRunStatus
import org.springframework.core.NestedRuntimeException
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
        try {
            val result = service.refresh()
            runs.finish(runId, PipelineRunStatus.SUCCEEDED, objectMapper.convertValue(result))
            report(result)
        } catch (e: NestedRuntimeException) {
            fail(runId, e)
        } catch (e: IllegalStateException) {
            fail(runId, e)
        } catch (e: IllegalArgumentException) {
            fail(runId, e)
        }
    }

    private fun report(result: FeatureRefresh) {
        if (result.brokenCompanies == 0) {
            incidents.resolveAutomatically(IncidentKind.RECOMMEND_FEATURE_FAILED)
            return
        }
        incidents.raise(
            IncidentKind.RECOMMEND_FEATURE_FAILED,
            "추천에 쓸 회사 값을 읽지 못한 회사가 ${result.brokenCompanies}곳 있어요.",
            mapOf("brokenCompanies" to result.brokenCompanies),
        )
    }

    // 메시지에는 접속 정보나 SQL 이 실릴 수 있어 종류만 남김
    private fun fail(
        runId: Long,
        cause: RuntimeException,
    ) {
        val error = mapOf("error" to cause.javaClass.simpleName)
        log.error("[RECOMMEND_FEATURE_FAILED] runId={}", runId, cause)
        runs.finish(runId, PipelineRunStatus.FAILED, error)
        incidents.raise(IncidentKind.RECOMMEND_FEATURE_FAILED, "추천에 쓸 공고와 회사 값을 계산하지 못했어요.", error)
    }
}
