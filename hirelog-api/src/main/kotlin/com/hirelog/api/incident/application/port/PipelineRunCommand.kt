package com.hirelog.api.incident.application.port

import com.hirelog.api.incident.domain.PipelineRun

interface PipelineRunCommand {

    /** 알리지 않은 성공 회차 하나를 잠가 가져옴. 다른 인스턴스가 잠근 행은 건너뜀 */
    fun lockNextUnnotifiedSuccess(jobName: String): PipelineRun?

    fun markNotified(id: Long)
}
