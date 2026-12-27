# src/recommend/safe_log.py

import logging


def log_error(
    logger: logging.Logger, event: str, error: Exception, **fields: int
) -> None:
    """DB 예외 메시지에 DSN 비밀번호가 실릴 수 있어 종류만 기록."""
    logger.error(event, extra={"error_type": type(error).__name__, **fields})
