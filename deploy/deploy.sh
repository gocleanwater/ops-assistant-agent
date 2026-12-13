#!/usr/bin/env bash
# 배포 스크립트. poll.sh 가 부른다. 손으로 돌릴 때: SSH_ORIGINAL_COMMAND="deploy <커밋 40자> frontend,backend" ~/deploy/deploy.sh
# 받는 명령:  ping  |  deploy <커밋 40자> <대상>
# 대상: frontend, rag, backend, seed 중 겹치지 않게 쉼표로 묶는다(순서 무관). 실행 순서는 늘 frontend → rag → backend → seed.
# rag·seed 는 서버의 훅($D/hooks/rag.sh, $D/hooks/seed.sh)이 실제 일을 한다. 훅이 없으면 건너뛴다.
# 종료 코드: 0 성공, 2 명령 형식, 3 잠금, 4 frontend 빌드, 5 마이그레이션 보호, 6 backend 응답 없음,
#           7 rag 훅 실패, 8 seed process 실패, 9 seed verify 실패.
set -euo pipefail
D=${DEPLOY_DIR:-/home/irv-lab/deploy}
SRC=$D/src
REPO=${DEPLOY_REPO:-https://github.com/gocleanwater/ops-assistant-agent.git}
read -r CMD SHA TARGETS _ <<<"${SSH_ORIGINAL_COMMAND:-} - - -"
say() { echo "[deploy] $*"; }

if [[ "$CMD" == "ping" ]]; then say "연결 확인됨"; exit 0; fi
[[ "$CMD" == "deploy" ]] || { say "알 수 없는 명령"; exit 2; }
[[ "$SHA" =~ ^[0-9a-f]{40}$ ]] || { say "커밋 형식이 아님"; exit 2; }
valid_targets() {
  local t seen=,
  [[ "$1" =~ ^[a-z]+(,[a-z]+)*$ ]] || return 1
  for t in ${1//,/ }; do
    [[ "$t" =~ ^(frontend|backend|rag|seed)$ && "$seen" != *,$t,* ]] || return 1
    seen="$seen$t,"
  done
}
valid_targets "$TARGETS" || { say "대상 형식이 아님"; exit 2; }
has() { [[ ",$TARGETS," == *,$1,* ]]; }

exec 9>"$D/.deploy.lock"
flock -w 600 9 || { say "다른 배포가 끝나지 않음"; exit 3; }
mkdir -p "$D/logs"
exec > >(tee -a "$D/logs/deploy-$(date +%m%d-%H%M%S)-${SHA:0:7}.log") 2>&1

[[ -d $SRC/.git ]] || git clone -q "$REPO" "$SRC"
git -C "$SRC" fetch -q origin "$SHA" 2>/dev/null || git -C "$SRC" fetch -q origin
git -C "$SRC" checkout -q --detach "$SHA"
git -C "$SRC" clean -qfdx -e frontend/node_modules
say "소스 ${SHA:0:7} ($(git -C "$SRC" log -1 --format=%s))"

rc=0
rag_failed=0
# compose 가 백엔드 빌드 위치로 쓴다. 어느 대상이든 같은 값을 보도록 여기서 정한다.
export BACKEND_CONTEXT=$SRC/backend
# 백엔드가 응답할 때까지 기다린다(최대 약 2분). backend 배포와 seed 뒤 재시작에서 함께 쓴다.
wait_backend() {
  local code
  for _ in $(seq 1 40); do
    code=$(curl -s -o /dev/null -m 3 -w '%{http_code}' -H 'X-Visitor-Id: 00000000-0000-4000-8000-000000000001' http://127.0.0.1:8081/api/v1/meta || true)
    [[ "$code" == 200 ]] && return 0
    sleep 3
  done
  return 1
}
# 훅 실행: 작업 폴더 $D, 입력 없음, 시간 제한. 훅이 받는 값은 DEPLOY_DIR, SRC, SHA 뿐이다.
run_hook() {
  local name=$1 limit=$2
  shift 2
  (cd "$D" && DEPLOY_DIR=$D SRC=$SRC SHA=$SHA timeout "$limit" "$D/hooks/$name.sh" "$@" </dev/null)
}
hook_ready() { [[ -f $D/hooks/$1.sh && -x $D/hooks/$1.sh ]]; }

if has frontend; then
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

if has rag; then
  if ! hook_ready rag; then
    say "rag: 훅(hooks/rag.sh)이 없거나 실행할 수 없어 건너뜀(실패 아님)"
  else
    say "rag: 훅 실행"
    if run_hook rag "${RAG_HOOK_TIMEOUT:-1800}"; then
      echo "$SHA" > "$D/.rag-sha"
      say "rag: 올림"
    else
      say "rag: 훅 실패(코드 $?). backend 는 계속 올리고 seed 는 건너뜀"
      rag_failed=1
      rc=7
    fi
  fi
fi

if has backend; then
  MIG=$SRC/backend/src/main/resources/db/migration
  # DB 에 이미 적용된 마이그레이션이 새 코드에 없으면 서버가 뜨지 않는다. 그런 커밋은 올리지 않는다.
  if [[ -f $D/.backend-migrations ]]; then
    while read -r f; do
      [[ -z "$f" || -f "$MIG/$f" ]] || { say "backend: 적용된 마이그레이션 $f 이 이 커밋에 없어 중단(더 옛 코드로 보임)"; exit 5; }
    done < "$D/.backend-migrations"
  fi
  cd "$D"
  docker image inspect ops-assistant-backend:latest >/dev/null 2>&1 && docker tag ops-assistant-backend:latest ops-assistant-backend:previous
  say "backend: 이미지 빌드"
  docker compose build -q backend </dev/null
  docker compose up -d --no-deps backend </dev/null
  if ! wait_backend; then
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

if has seed; then
  failures=$(cat "$D/.seed-failures" 2>/dev/null || true)
  [[ "$failures" =~ ^[0-9]+$ ]] || failures=0
  if ! hook_ready seed; then
    say "seed: 훅(hooks/seed.sh)이 없거나 실행할 수 없어 건너뜀(실패 아님)"
  elif [[ $rag_failed == 1 ]]; then
    say "seed: 이번 rag 가 실패해 건너뜀"
  elif (( failures >= 2 )) && [[ "${SEED_FORCE:-}" != 1 ]]; then
    say "seed: process 가 연달아 ${failures}번 실패해 Claude 사용량을 지키려고 자동 시드 처리를 멈춰 둠. 원인을 고친 뒤 $D/.seed-failures 를 지우면 다시 돈다(손으로 돌릴 때는 SEED_FORCE=1)"
  else
    say "seed: process"
    if ! run_hook seed "${SEED_HOOK_TIMEOUT:-7200}" process; then
      echo $((failures + 1)) > "$D/.seed-failures"
      say "seed: process 실패(연속 $((failures + 1))번째). verify 는 돌리지 않음"
      rc=8
    else
      rm -f "$D/.seed-failures"
      # 공개 백엔드는 고정 데이터를 메모리에 들고 있으므로 다시 띄워 새 결과를 읽게 한다.
      say "seed: 백엔드 다시 시작"
      if ! (cd "$D" && docker compose restart backend </dev/null) || ! wait_backend; then
        say "seed: 다시 시작한 백엔드가 응답하지 않음"
        (cd "$D" && docker compose logs --tail 40 backend </dev/null) || true
        exit 6
      fi
      # process 가 끝난 커밋을 적는다. verify 가 실패해도 적어야, 뒤 커밋마다 process 와 재시작을 되풀이하지 않는다.
      echo "$SHA" > "$D/.seed-sha"
      say "seed: verify"
      if run_hook seed "${SEED_HOOK_TIMEOUT:-7200}" verify; then
        rm -f "$D/.seed-verify-failed"
        say "seed: 끝"
      else
        echo "$SHA" > "$D/.seed-verify-failed"
        say "seed: verify 실패. 처리 결과가 검사를 통과하지 못함(.seed-verify-failed 에 커밋을 적음. backend/ 나 rag/ 가 바뀌기 전에는 다시 돌지 않는다)"
        rc=9
      fi
    fi
  fi
fi

if [[ $rc != 0 ]]; then say "실패한 단계가 있음(코드 $rc)"; exit "$rc"; fi
say "끝"
