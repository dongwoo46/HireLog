#!/bin/bash
# 이미지마다 최근 두 버전만 남김: 지금 버전과 바로 앞 버전(되돌리기용)
# 컨테이너가 쓰는 이미지는 멈춰 있어도 docker 가 삭제를 거부해 남음
#
#   prune-old-images.sh ghcr.io/dongwoo46/hirelog-api
set -euo pipefail

IMAGE=$1
KEEP=2

# 태그가 없는 것은 docker image prune 이 맡음
old_versions() {
  docker image ls --filter dangling=false --format '{{.ID}} {{.Repository}}:{{.Tag}}' "$IMAGE" |
    awk -v keep=$KEEP '!($1 in seen) { seen[$1] = ++count } seen[$1] > keep { print $2 }'
}

old_versions | while read -r version; do
  docker image rm "$version" > /dev/null 2>&1 && echo "지움 $version" || echo "사용 중이라 남김 $version"
done
echo "남은 $IMAGE: $(docker image ls -q "$IMAGE" | sort -u | wc -l)개"
