#!/bin/bash
# 30일 지난 로그 파일 삭제. 두 서버에서 cron 이 매주 root 로 실행(/etc/cron.d/hirelog-log-cleanup)
# 컨테이너 로그는 대상이 아님. 밖에서 비우면 docker logs 와 Promtail 이 새 줄을 못 읽음(2026-12-27 데스크탑)
# Actions 기록이 공개라 이름과 크기만 출력. 로그 내용은 출력 금지
#
#   preview  지울 대상만 보임
#   run      지움
set -euo pipefail

KEEP_DAYS=30
COMPRESS_AFTER_DAYS=7
DB_LOG_DIR=${DB_LOG_DIR:-/home/hirelog/data/postgres/log}

expired_db_logs() {
  find "$DB_LOG_DIR" -type f \( -name '*.log' -o -name '*.log.gz' \) -mtime +$KEEP_DAYS "$@"
}

disk_used() {
  df --output=pcent / | tail -n 1 | tr -d ' '
}

preview() {
  echo "시간대 $(date +%Z), 디스크 $(disk_used)"
  if [ -d "$DB_LOG_DIR" ]; then
    echo "== 지울 DB 로그(${KEEP_DAYS}일 지남)"
    expired_db_logs -printf '%s %TY-%Tm-%Td\n' | sort -k2 | awk '
      { n++; bytes += $1; if (n == 1) first = $2; last = $2 }
      END { printf "%d개 %.0fMB (%s ~ %s)\n", n, bytes / 1048576, first, last }'
  fi
  echo "== 시스템 로그(${KEEP_DAYS}일 지난 journal 을 지움)"
  journalctl --disk-usage
  du -xh --max-depth=1 /var/log | sort -rh | head -n 8
}

clean_db_logs() {
  [ -d "$DB_LOG_DIR" ] || return 0
  expired_db_logs -delete
  # 압축해도 수정 시각이 남아 30일을 그대로 셈
  find "$DB_LOG_DIR" -type f -name '*.log' -mtime +$COMPRESS_AFTER_DAYS -exec gzip -f {} +
}

run() {
  echo "$(date '+%F %T') 시작, 디스크 $(disk_used)"
  clean_db_logs
  journalctl --quiet --vacuum-time=${KEEP_DAYS}d
  echo "$(date '+%F %T') 끝, 디스크 $(disk_used)"
}

case "${1:-}" in
  preview) preview ;;
  run) run ;;
  *)
    echo "사용법: $0 preview|run"
    exit 2
    ;;
esac
