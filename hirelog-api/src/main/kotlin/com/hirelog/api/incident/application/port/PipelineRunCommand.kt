package com.hirelog.api.incident.application.port

import com.hirelog.api.incident.domain.PipelineRun
import com.hirelog.api.incident.domain.PipelineRunStatus

interface PipelineRunCommand {
    /** 알리지 않은 성공 회차 하나를 잠가 가져옴. 다른 인스턴스가 잠근 행은 건너뜀 */
    fun lockNextUnnotifiedSuccess(jobName: String): PipelineRun?

    fun markNotified(id: Long)

    /**
     * 재시작으로 끊겨 «실행 중» 으로 남은 앞 실행은 실패로 닫음
     *
     * @return 실행 번호
     */
    fun start(jobName: String): Long

    fun finish(
        id: Long,
        status: PipelineRunStatus,
        metrics: Map<String, Any?>,
    )
}
