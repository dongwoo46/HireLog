#!/bin/bash
# 2번 서버에서 로그가 큰 컨테이너 셋만 새 compose 로 다시 만듦(크기 제한 50MB 3개). 쌓인 로그는 함께 지워짐
# infra.yml 은 전체 up -d 라 DB, Kafka 재생성 위험
#
#   preview  다시 만들 것과 서버 compose 와 다른 줄만 보임
#   limit    다시 만듦
set -euo pipefail

WORKDIR=${WORKDIR:-/home/hirelog}
NEW=${NEW:-$WORKDIR/cleanup/docker/infra/docker-compose.prod.yml}
CURRENT=$WORKDIR/docker-compose.prod.yml
TARGETS="kafka-exporter debezium pgbouncer"
WAIT_SECONDS=180

log_sizes() {
  for name in $TARGETS; do
    path=$(docker inspect --format '{{.LogPath}}' "$name")
    printf '%s\t%s\t제한 %s\n' "$(sudo du -h "$path" | cut -f1)" "$name" \
      "$(docker inspect --format '{{index .HostConfig.LogConfig.Config "max-size"}}' "$name")"
  done
}

other_containers() {
  docker ps --no-trunc --format '{{.Names}} {{.ID}}' | grep -vE "^(${TARGETS// /|}) " | sort
}

state() {
  docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$1"
}

wait_ready() {
  local name=$1 deadline=$((SECONDS + WAIT_SECONDS))
  until [[ $(state "$name") =~ ^(healthy|running)$ ]]; do
    if [ $SECONDS -ge $deadline ]; then
      echo "❌ $name $(state "$name")"
      return 1
    fi
    sleep 3
  done
  echo "✅ $name $(state "$name")"
}

preview() {
  echo "== 다시 만들 컨테이너와 지워질 로그"
  log_sizes
  echo "== 서버의 compose 와 다른 줄"
  diff "$CURRENT" "$NEW" || true
}

limit() {
  local before
  before=$(other_containers)
  cp "$CURRENT" "$CURRENT.before-log-limit"
  cp "$NEW" "$CURRENT"
  # shellcheck disable=SC2086
  docker compose --env-file "$WORKDIR/.env.prod" -f "$CURRENT" up -d --no-deps --no-build $TARGETS
  for name in $TARGETS; do wait_ready "$name"; done
  if [ "$before" != "$(other_containers)" ]; then
    echo "❌ 다른 컨테이너가 바뀜"
    docker ps --format 'table {{.Names}}\t{{.Status}}'
    exit 1
  fi
  echo "✅ 다른 컨테이너 그대로"
  log_sizes
}

case "${1:-}" in
  preview) preview ;;
  limit) limit ;;
  *)
    echo "사용법: $0 preview|limit"
    exit 2
    ;;
esac
