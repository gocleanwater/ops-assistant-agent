#!/usr/bin/env bash
# deploy.sh·poll.sh 검사. 네트워크·docker·서버 없이 임시 폴더에서 돈다. Linux·macOS 모두.
# 돌리기: bash deploy/tests/run.sh
set -uo pipefail
HERE=$(cd "$(dirname "$0")/.." && pwd)
T=$(mktemp -d "${TMPDIR:-/tmp}/deploytest.XXXXXX")
trap 'rm -rf "$T"' EXIT

BIN=$T/bin
mkdir -p "$BIN"
export FAKE_LOG=$T/calls.log FAKE_STATE=$T/state
export DEPLOY_DIR=$T/d DEPLOY_REPO=$T/origin.git DEPLOY_API=http://fake-api
D=$DEPLOY_DIR

# ---- 가짜 명령 ----
cat > "$BIN/docker" <<'EOF'
#!/usr/bin/env bash
echo "docker $*" >> "$FAKE_LOG"
case "$1" in
  image) [[ -f $FAKE_STATE/image-exists ]] ;;
  run)
    for a in "$@"; do
      case $a in *:/app) mkdir -p "${a%:/app}/dist"; echo x > "${a%:/app}/dist/index.html" ;; esac
    done ;;
esac
EOF
cat > "$BIN/curl" <<'EOF'
#!/usr/bin/env bash
case "$*" in
  *actions/workflows*) echo "curl api" >> "$FAKE_LOG"; cat "$FAKE_STATE/runs.json"; exit 0 ;;
esac
cat "$FAKE_STATE/health" 2>/dev/null || printf 200
EOF
cat > "$BIN/rsync" <<'EOF'
#!/usr/bin/env bash
echo "rsync $*" >> "$FAKE_LOG"
EOF
printf '#!/usr/bin/env bash\nexit 0\n' > "$BIN/sleep"
command -v flock >/dev/null 2>&1 || printf '#!/usr/bin/env bash\nexit 0\n' > "$BIN/flock"
command -v timeout >/dev/null 2>&1 || printf '#!/usr/bin/env bash\nshift\nexec "$@"\n' > "$BIN/timeout"
chmod +x "$BIN"/*
export PATH=$BIN:$PATH

# ---- 원격 저장소: c1 전부, c2 rag 만, c3 backend 만, c4 문서만 ----
git init -q --bare "$DEPLOY_REPO"
W=$T/work
git init -q "$W"
g() { git -C "$W" -c user.name=t -c user.email=t@t "$@"; }
mkdir -p "$W/frontend" "$W/backend/src/main/resources/db/migration" "$W/rag/app"
echo '{}' > "$W/frontend/package.json"
echo 'create table t(id int);' > "$W/backend/src/main/resources/db/migration/V1__init.sql"
echo 'x = 1' > "$W/rag/app/main.py"
g add -A && g commit -qm c1; C1=$(g rev-parse HEAD)
echo 'x = 2' > "$W/rag/app/main.py"; g commit -qam c2; C2=$(g rev-parse HEAD)
echo 'create table u(id int);' > "$W/backend/src/main/resources/db/migration/V2__u.sql"
g add -A && g commit -qm c3; C3=$(g rev-parse HEAD)
echo doc > "$W/README.md"; g add -A && g commit -qm c4; C4=$(g rev-parse HEAD)
g push -q "$DEPLOY_REPO" "$C4:refs/heads/develop"
set_head() { g push -qf "$DEPLOY_REPO" "$1:refs/heads/develop"; }

# ---- 도우미 ----
reset() {
  rm -rf "$D" "$FAKE_STATE" "$FAKE_LOG"
  mkdir -p "$D/hooks" "$FAKE_STATE"
  : > "$FAKE_LOG"
  printf '{"workflow_runs":[{"status":"completed","conclusion":"success","id":1,"run_attempt":1}]}' > "$FAKE_STATE/runs.json"
}
# 훅 설치: rag 는 $FAKE_STATE/rag-rc, seed 는 $FAKE_STATE/seed-<명령>-rc 로 종료 코드를 정한다.
install_hooks() {
  cat > "$D/hooks/rag.sh" <<'EOF'
#!/usr/bin/env bash
echo "rag $* cwd=$(pwd -P) sha=$SHA" >> "$FAKE_LOG"
exit "$(cat "$FAKE_STATE/rag-rc" 2>/dev/null || echo 0)"
EOF
  cat > "$D/hooks/seed.sh" <<'EOF'
#!/usr/bin/env bash
echo "seed $*" >> "$FAKE_LOG"
exit "$(cat "$FAKE_STATE/seed-$1-rc" 2>/dev/null || echo 0)"
EOF
  chmod +x "$D/hooks/rag.sh" "$D/hooks/seed.sh"
}
deploy() { # <sha> <대상> : 종료 코드를 RC 에 둔다
  SSH_ORIGINAL_COMMAND="deploy $1 $2" "$HERE/deploy.sh" > "$T/out" 2>&1
  RC=$?
}
poll() { # deploy.sh 대신 받은 명령만 적는 가짜를 둔다
  printf '#!/usr/bin/env bash\necho "DEPLOY $SSH_ORIGINAL_COMMAND" >> "$FAKE_LOG"\n' > "$D/deploy.sh"
  chmod +x "$D/deploy.sh"
  "$HERE/poll.sh" > "$T/out" 2>&1
  RC=$?
}
calls() { grep -E "$1" "$FAKE_LOG" || true; }
pass=0 fail=0 errs=""
check() { [[ "$2" == "$3" ]] || errs="$errs; $1: 기대 [$3] 실제 [$2]"; }
finish() {
  if [[ -z "$errs" ]]; then pass=$((pass + 1)); echo "PASS $1"
  else fail=$((fail + 1)); echo "FAIL $1${errs}"; sed 's/^/    | /' "$T/out"; fi
  errs=""
}
nl=$'\n'

# (1) 훅 없음: docker 호출이 예전과 같고 rag·seed 는 돌지 않는다
reset
deploy "$C1" frontend,backend
check rc "$RC" 0
expected="docker run --rm --user $(id -u):$(id -g) -e HOME=/tmp -e VITE_API_BASE_URL=/ -v $D/src/frontend:/app -w /app node:22-slim sh -c npm ci --no-audit --no-fund && npm run build${nl}docker image inspect ops-assistant-backend:latest${nl}docker compose build -q backend${nl}docker compose up -d --no-deps backend${nl}docker compose restart web"
check docker "$(calls '^docker')" "$expected"
check backend-sha "$(cat "$D/.backend-sha")" "$C1"
check frontend-sha "$(cat "$D/.frontend-sha")" "$C1"
: > "$FAKE_LOG"
deploy "$C1" seed,rag,backend,frontend
check rc-all "$RC" 0
check docker-all "$(calls '^docker')" "$expected"
check hooks "$(calls '^(rag|seed)')" ""
check no-state "$(ls "$D"/.rag-sha "$D"/.seed-sha 2>/dev/null)" ""
finish "1 훅 없음: 예전과 같은 docker 호출, rag·seed 건너뜀"

# (2) rag 훅 성공 → .rag-sha
reset; install_hooks
deploy "$C2" rag
check rc "$RC" 0
check rag-sha "$(cat "$D/.rag-sha" 2>/dev/null)" "$C2"
check hook "$(calls '^rag')" "rag  cwd=$(cd "$D" && pwd -P) sha=$C2"
check docker "$(calls '^docker')" ""
finish "2 rag 훅 성공: .rag-sha 기록"

# (3) rag 실패 → backend 는 올리고 seed 건너뜀, 코드 7
reset; install_hooks; echo 1 > "$FAKE_STATE/rag-rc"
deploy "$C3" rag,backend,seed
check rc "$RC" 7
check backend-sha "$(cat "$D/.backend-sha" 2>/dev/null)" "$C3"
check seed "$(calls '^seed')" ""
check rag-sha "$(ls "$D/.rag-sha" 2>/dev/null)" ""
finish "3 rag 실패: backend 계속, seed 건너뜀, 코드 7"

# (4) seed process·verify 성공 → process, 백엔드 재시작, verify 순서, .seed-sha
reset; install_hooks
deploy "$C3" seed
check rc "$RC" 0
check order "$(calls '^(seed|docker compose restart backend)')" "seed process${nl}docker compose restart backend${nl}seed verify"
check seed-sha "$(cat "$D/.seed-sha" 2>/dev/null)" "$C3"
finish "4 seed 성공: process → 백엔드 재시작 → verify, .seed-sha 기록"

# (5) process 실패 → .seed-failures 1, 코드 8, verify 안 함
reset; install_hooks; echo 1 > "$FAKE_STATE/seed-process-rc"
deploy "$C3" seed
check rc "$RC" 8
check failures "$(cat "$D/.seed-failures" 2>/dev/null)" 1
check calls "$(calls '^(seed|docker)')" "seed process"
finish "5 process 실패: 실패 횟수 1, 코드 8, verify 안 함"

# (6) 두 번 실패하면 세 번째는 훅을 부르지 않는다. SEED_FORCE=1 이면 돈다
deploy "$C3" seed
check rc2 "$RC" 8
check failures2 "$(cat "$D/.seed-failures" 2>/dev/null)" 2
: > "$FAKE_LOG"
deploy "$C3" seed
check rc3 "$RC" 0
check paused "$(calls '^seed')" ""
for _ in 1 2 3 4 5 6 7 8 9 10; do grep -q 'seed-failures' "$T/out" && break; /bin/sleep 0.2; done
check msg "$(grep -c 'seed-failures' "$T/out")" 1
rm -f "$FAKE_STATE/seed-process-rc"
SEED_FORCE=1 deploy "$C3" seed
check rc-force "$RC" 0
check forced "$(calls '^seed')" "seed process${nl}seed verify"
check failures-cleared "$(ls "$D/.seed-failures" 2>/dev/null)" ""
finish "6 연속 실패 2번이면 멈춤, SEED_FORCE=1 이면 실행"

# (7) verify 실패 → 코드 9, .seed-sha 는 process 가 끝난 커밋, .seed-verify-failed 기록, .seed-failures 건드리지 않음
reset; install_hooks; echo 1 > "$FAKE_STATE/seed-verify-rc"; echo "$C1" > "$D/.seed-sha"
deploy "$C3" seed
check rc "$RC" 9
check seed-sha "$(cat "$D/.seed-sha")" "$C3"
check verify-failed "$(cat "$D/.seed-verify-failed" 2>/dev/null)" "$C3"
check failures "$(ls "$D/.seed-failures" 2>/dev/null)" ""
check order "$(calls '^(seed|docker compose restart backend)')" "seed process${nl}docker compose restart backend${nl}seed verify"
finish "7 verify 실패: 코드 9, .seed-verify-failed 기록, 실패 횟수 그대로"

# (8) 백엔드 응답 없음 → 코드 6, seed 안 돈다. seed 뒤 재시작이 응답 없어도 코드 6, verify 안 함
reset; install_hooks; echo 000 > "$FAKE_STATE/health"
deploy "$C3" backend,seed
check rc "$RC" 6
check seed "$(calls '^seed')" ""
: > "$FAKE_LOG"
deploy "$C3" seed
check rc-restart "$RC" 6
check seed-restart "$(calls '^seed')" "seed process"
finish "8 백엔드 응답 없음: 코드 6, seed(verify) 안 돈다"

# (9) poll.sh 대상 고르기
reset; install_hooks; set_head "$C3"
for f in frontend backend rag seed; do echo "$C1" > "$D/.$f-sha"; done
poll
check a "$(calls '^DEPLOY')" "DEPLOY deploy $C3 rag,backend,seed"
reset; install_hooks; set_head "$C3"
for f in frontend backend rag; do echo "$C3" > "$D/.$f-sha"; done; echo "$C1" > "$D/.seed-sha"
poll
check b "$(calls '^DEPLOY')" "DEPLOY deploy $C3 seed"
reset; install_hooks; set_head "$C4"
for f in frontend backend rag seed; do echo "$C3" > "$D/.$f-sha"; done
poll
check c "$(calls '^DEPLOY')" ""
check c-last "$(cat "$D/.last-sha" 2>/dev/null)" "$C4"
reset; set_head "$C4"
poll
check d-nohooks "$(calls '^DEPLOY')" "DEPLOY deploy $C4 frontend,backend"
reset; install_hooks; set_head "$C4"
poll
check e-fresh "$(calls '^DEPLOY')" "DEPLOY deploy $C4 frontend,rag,backend,seed"
reset; install_hooks; set_head "$C3"
for f in frontend backend; do echo "$C3" > "$D/.$f-sha"; done; echo "$C1" > "$D/.rag-sha"; echo "$C3" > "$D/.seed-sha"
poll
check f-rag-forces-seed "$(calls '^DEPLOY')" "DEPLOY deploy $C3 rag,seed"
finish "9 poll.sh: rag,backend,seed / seed 만 / 없음 / 훅 없음 / 처음"

# (10) 잘못된 대상은 코드 2
reset
for bad in "" web frontend,frontend "frontend," ",rag" "rag;seed" FRONTEND "frontend,backend,rag,seed,x" "seed,seed"; do
  deploy "$C1" "$bad"
  check "[$bad]" "$RC" 2
done
check calls "$(cat "$FAKE_LOG")" ""
finish "10 잘못된 대상 거절(코드 2)"

echo "통과 $pass / $((pass + fail))"
[[ $fail == 0 ]]
