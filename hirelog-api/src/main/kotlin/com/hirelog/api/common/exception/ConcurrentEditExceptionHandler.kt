package com.hirelog.api.common.exception

import com.hirelog.api.common.logging.log
import jakarta.servlet.http.HttpServletRequest
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.time.Instant

/** 같은 데이터를 동시에 고친 충돌. GlobalExceptionHandler 의 500 보다 먼저 걸려야 함 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class ConcurrentEditExceptionHandler {
    @ExceptionHandler(OptimisticLockingFailureException::class)
    fun handleConcurrentEdit(
        ex: OptimisticLockingFailureException,
        request: HttpServletRequest,
    ): ResponseEntity<ErrorResponse> {
        val status = HttpStatus.CONFLICT
        log.warn("[CONCURRENT_EDIT] path={}, method={}", request.requestURI, request.method, ex)
        return ResponseEntity.status(status).body(
            ErrorResponse(
                timestamp = Instant.now(),
                status = status.value(),
                error = "CONCURRENT_EDIT",
                message = "다른 작업이 같은 내용을 먼저 고쳤습니다. 새로고침한 뒤 다시 시도해주세요.",
                path = request.requestURI,
            ),
        )
    }
}
