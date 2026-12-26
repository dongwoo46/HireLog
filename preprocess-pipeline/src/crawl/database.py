# src/crawl/database.py

import os
from urllib.parse import parse_qs, urlsplit

import psycopg
from psycopg.conninfo import make_conninfo

# DB 가 응답하지 않을 때 스케줄러가 영원히 기다리지 않게 하는 상한
_CONNECT_TIMEOUT_SECONDS = 10
_JDBC_PREFIX = "jdbc:postgresql://"


def connect(dsn: str) -> psycopg.Connection:
    # 운영은 PgBouncer 트랜잭션 모드: 서버 쪽 prepared statement 가 다른 연결과 이름이 겹침
    return psycopg.connect(
        dsn, connect_timeout=_CONNECT_TIMEOUT_SECONDS, prepare_threshold=None
    )


def read_dsn() -> str:
    """CRAWL_DB_DSN, 없으면 같은 서버의 API 가 쓰는 DB_URL·DB_USERNAME·DB_PASSWORD. 둘 다 없으면 빈 문자열."""
    dsn = os.environ.get("CRAWL_DB_DSN", "").strip()
    jdbc_url = os.environ.get("DB_URL", "").strip()
    if dsn or not jdbc_url:
        return dsn
    if not jdbc_url.startswith(_JDBC_PREFIX):
        raise ValueError("DB_URL must start with " + _JDBC_PREFIX)
    if not os.environ.get("DB_USERNAME") or not os.environ.get("DB_PASSWORD"):
        raise ValueError("DB_USERNAME and DB_PASSWORD are required with DB_URL")

    parts = urlsplit(jdbc_url[len("jdbc:"):])
    sslmode = parse_qs(parts.query).get("sslmode", [None])[0]
    return make_conninfo(
        host=parts.hostname,
        port=parts.port,
        dbname=parts.path.lstrip("/"),
        user=os.environ["DB_USERNAME"],
        password=os.environ["DB_PASSWORD"],
        sslmode=sslmode,
    )
