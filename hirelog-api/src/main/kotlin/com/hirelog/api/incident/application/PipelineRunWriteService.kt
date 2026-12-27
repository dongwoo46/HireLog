package com.hirelog.api.incident.application

import com.hirelog.api.incident.application.port.PipelineRunCommand
import com.hirelog.api.incident.domain.PipelineRunStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** Spring 이 돌리는 정기 작업의 실행 기록. 수집기(Python)는 같은 표에 직접 씀 */
@Service
class PipelineRunWriteService(
    private val command: PipelineRunCommand,
) {
    /** @return 실행 번호 */
    @Transactional
    fun start(jobName: String): Long = command.start(jobName)

    @Transactional
    fun finish(
        id: Long,
        status: PipelineRunStatus,
        metrics: Map<String, Any?>,
    ) = command.finish(id, status, metrics)
}
