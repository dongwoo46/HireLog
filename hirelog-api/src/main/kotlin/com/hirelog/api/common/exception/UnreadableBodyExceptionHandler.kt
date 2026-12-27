package com.hirelog.api.common.exception

import com.hirelog.api.common.logging.log
import jakarta.servlet.http.HttpServletRequest
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.time.Instant

/** 읽을 수 없거나 값이 범위를 벗어난 요청 본문. GlobalExceptionHandler 의 500 보다 먼저 걸려야 함 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class UnreadableBodyExceptionHandler {
    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleUnreadableBody(
        ex: HttpMessageNotReadableException,
        request: HttpServletRequest,
    ): ResponseEntity<ErrorResponse> {
        val status = HttpStatus.BAD_REQUEST
        // 예외 메시지에는 보낸 값이 실려 종류만 남김
        log.warn("[UNREADABLE_BODY] path={}, method={}, cause={}", request.requestURI, request.method, ex.cause?.javaClass?.simpleName)
        return ResponseEntity.status(status).body(
            ErrorResponse(
                timestamp = Instant.now(),
                status = status.value(),
                error = BusinessErrorCode.INVALID_REQUEST_PARAMETER.code,
                message = "요청 본문이 올바르지 않습니다.",
                path = request.requestURI,
            ),
        )
    }
}
