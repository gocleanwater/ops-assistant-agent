#!/usr/bin/env bash
# 배포 스크립트. poll.sh 가 부른다. 손으로 돌릴 때: SSH_ORIGINAL_COMMAND="deploy <커밋 40자> frontend,backend" ~/deploy/deploy.sh
# 받는 명령:  ping  |  deploy <커밋 40자> <frontend|backend|frontend,backend>
set -euo pipefail
D=/home/irv-lab/deploy
SRC=$D/src
REPO=https://github.com/gocleanwater/ops-assistant-agent.git
read -r CMD SHA TARGETS _ <<<"${SSH_ORIGINAL_COMMAND:-} - - -"
say() { echo "[deploy] $*"; }

if [[ "$CMD" == "ping" ]]; then say "연결 확인됨"; exit 0; fi
[[ "$CMD" == "deploy" ]] || { say "알 수 없는 명령"; exit 2; }
[[ "$SHA" =~ ^[0-9a-f]{40}$ ]] || { say "커밋 형식이 아님"; exit 2; }
[[ "$TARGETS" =~ ^(frontend|backend)(,(frontend|backend))?$ ]] || { say "대상 형식이 아님"; exit 2; }

exec 9>"$D/.deploy.lock"
flock -w 600 9 || { say "다른 배포가 끝나지 않음"; exit 3; }
mkdir -p "$D/logs"
exec > >(tee -a "$D/logs/deploy-$(date +%m%d-%H%M%S)-${SHA:0:7}.log") 2>&1

[[ -d $SRC/.git ]] || git clone -q "$REPO" "$SRC"
git -C "$SRC" fetch -q origin "$SHA" 2>/dev/null || git -C "$SRC" fetch -q origin
git -C "$SRC" checkout -q --detach "$SHA"
git -C "$SRC" clean -qfdx -e frontend/node_modules
say "소스 ${SHA:0:7} ($(git -C "$SRC" log -1 --format=%s))"

if [[ ",$TARGETS," == *,frontend,* ]]; then
  if [[ ! -f $SRC/frontend/package.json ]]; then
    say "frontend: 이 커밋에 frontend 폴더가 없어 건너뜀"
  else
    say "frontend: 빌드"
    docker run --rm --user "$(id -u):$(id -g)" -e HOME=/tmp -e VITE_API_BASE_URL=/ \
      -v "$SRC/frontend:/app" -w /app node:22-slim sh -c 'npm ci --no-audit --no-fund && npm run build' </dev/null
    [[ -f $SRC/frontend/dist/index.html ]] || { say "frontend: 빌드 결과 없음"; exit 4; }
    # 폴더 자체는 nginx 가 물고 있으므로 지우지 않고 내용만 맞춘다. 새 파일을 먼저 넣고 index.html 을 마지막에 바꾼다.
    rsync -a --exclude index.html "$SRC/frontend/dist/" "$D/web/dist/"
    rsync -a --delete "$SRC/frontend/dist/" "$D/web/dist/"
    echo "$SHA" > "$D/.frontend-sha"
    say "frontend: 올림"
  fi
fi

if [[ ",$TARGETS," == *,backend,* ]]; then
  MIG=$SRC/backend/src/main/resources/db/migration
  # DB 에 이미 적용된 마이그레이션이 새 코드에 없으면 서버가 뜨지 않는다. 그런 커밋은 올리지 않는다.
  if [[ -f $D/.backend-migrations ]]; then
    while read -r f; do
      [[ -z "$f" || -f "$MIG/$f" ]] || { say "backend: 적용된 마이그레이션 $f 이 이 커밋에 없어 중단(더 옛 코드로 보임)"; exit 5; }
    done < "$D/.backend-migrations"
  fi
  cd "$D"
  export BACKEND_CONTEXT=$SRC/backend
  docker image inspect ops-assistant-backend:latest >/dev/null 2>&1 && docker tag ops-assistant-backend:latest ops-assistant-backend:previous
  say "backend: 이미지 빌드"
  docker compose build -q backend </dev/null
  docker compose up -d --no-deps backend </dev/null
  ok=0
  for _ in $(seq 1 40); do
    code=$(curl -s -o /dev/null -m 3 -w '%{http_code}' -H 'X-Visitor-Id: 00000000-0000-4000-8000-000000000001' http://127.0.0.1:8081/api/v1/meta || true)
    [[ "$code" == 200 ]] && { ok=1; break; }
    sleep 3
  done
  if [[ $ok != 1 ]]; then
    say "backend: 새 서버가 응답하지 않아 이전 이미지로 되돌림"
    docker compose logs --tail 40 backend </dev/null || true
    if docker image inspect ops-assistant-backend:previous >/dev/null 2>&1; then
      docker tag ops-assistant-backend:previous ops-assistant-backend:latest
      docker compose up -d --no-deps --no-build backend </dev/null
    fi
    exit 6
  fi
  ls "$MIG" > "$D/.backend-migrations"
  echo "$SHA" > "$D/.backend-sha"
  docker compose restart web </dev/null >/dev/null 2>&1 || true
  say "backend: 올림"
fi
say "끝"
