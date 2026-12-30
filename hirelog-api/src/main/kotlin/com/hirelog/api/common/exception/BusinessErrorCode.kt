package com.hirelog.api.common.exception

import org.springframework.http.HttpStatus

enum class BusinessErrorCode(
    val status: HttpStatus,
    val code: String,
    val defaultMessage: String,
) {
    INVALID_REVIEW_FILTER(
        status = HttpStatus.BAD_REQUEST,
        code = "INVALID_REVIEW_FILTER",
        defaultMessage = "리뷰 필터 조건이 올바르지 않습니다.",
    ),
    INVALID_REQUEST_PARAMETER(
        status = HttpStatus.BAD_REQUEST,
        code = "INVALID_REQUEST_PARAMETER",
        defaultMessage = "요청 파라미터가 올바르지 않습니다.",
    ),
    CAREER_PROFILE_TOO_LARGE(
        status = HttpStatus.PAYLOAD_TOO_LARGE,
        code = "CAREER_PROFILE_TOO_LARGE",
        defaultMessage = "커리어 파일이 6MB보다 커요.",
    ),
    CAREER_SYNC_TOO_LARGE(
        status = HttpStatus.PAYLOAD_TOO_LARGE,
        code = "CAREER_SYNC_TOO_LARGE",
        defaultMessage = "동기화 요청이 1MB보다 커요.",
    ),
    CAREER_SYNC_DELETE_LIMIT(
        status = HttpStatus.CONFLICT,
        code = "CAREER_SYNC_DELETE_LIMIT",
        defaultMessage = "한 번에 20%를 넘게 지우는 목록이라 거절했어요.",
    ),
    CAREER_PROFILE_REQUIRED(
        status = HttpStatus.CONFLICT,
        code = "CAREER_PROFILE_REQUIRED",
        defaultMessage = "추천을 계산하려면 커리어 파일이 필요해요.",
    ),
    PENSION_SEARCH_UNAVAILABLE(
        status = HttpStatus.SERVICE_UNAVAILABLE,
        code = "PENSION_SEARCH_UNAVAILABLE",
        defaultMessage = "국민연금 검색을 지금 쓸 수 없어요. 잠시 뒤에 다시 눌러 주세요.",
    ),
    PENSION_SEARCH_LIMIT_EXCEEDED(
        status = HttpStatus.TOO_MANY_REQUESTS,
        code = "PENSION_SEARCH_LIMIT_EXCEEDED",
        defaultMessage = "오늘 국민연금 검색 횟수를 다 썼어요. 내일 다시 눌러 주세요.",
    ),
    LOGIN_REQUIRED(
        status = HttpStatus.UNAUTHORIZED,
        code = "LOGIN_REQUIRED",
        defaultMessage = "로그인이 필요합니다.",
    ),
    RAG_RATE_LIMIT_EXCEEDED(
        status = HttpStatus.TOO_MANY_REQUESTS,
        code = "RAG_RATE_LIMIT_EXCEEDED",
        defaultMessage = "RAG 일일 질문 횟수(3회)를 초과했습니다. 내일 다시 시도해주세요.",
    ),
}
