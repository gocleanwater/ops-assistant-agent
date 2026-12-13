#!/usr/bin/env bash
# 1분마다 cron 이 부른다. develop 에 새 커밋이 있고 GitHub Actions 검사(ci.yml)가 통과했으면 deploy.sh 로 올린다.
# 상태 파일: .last-sha = 마지막으로 판정을 끝낸 커밋, .failed-run = 검사 실패로 본 "커밋 실행id 시도번호",
#           .frontend-sha/.backend-sha/.rag-sha/.seed-sha = 실제로 올라간(처리된) 커밋(deploy.sh 가 적는다).
# rag·seed 는 서버에 훅($D/hooks/rag.sh, $D/hooks/seed.sh)이 실행 가능하게 있을 때만 대상이 된다.
set -euo pipefail
D=${DEPLOY_DIR:-/home/irv-lab/deploy}
SRC=$D/src
SLUG=gocleanwater/ops-assistant-agent
REPO=${DEPLOY_REPO:-https://github.com/$SLUG.git}
API=${DEPLOY_API:-https://api.github.com}
BRANCH=develop
exec 8>"$D/.poll.lock"; flock -n 8 || exit 0
log() { echo "$(date '+%F %T') $*" >> "$D/logs/poll.log"; }
mkdir -p "$D/logs"

new=$(git ls-remote "$REPO" "refs/heads/$BRANCH" | cut -f1)
[[ "$new" =~ ^[0-9a-f]{40}$ ]] || exit 0
last=$(cat "$D/.last-sha" 2>/dev/null || true)
[[ "$new" == "$last" ]] && exit 0

# 검사 실패로 본 커밋은 Actions 에서 다시 돌릴 수 있으므로 계속 보되, API 한도(시간당 60회) 때문에 5분에 한 번만 묻는다.
failed=$(cat "$D/.failed-run" 2>/dev/null || true)
if [[ "${failed%% *}" == "$new" && -n "$(find "$D/.failed-run" -mmin -5 2>/dev/null || true)" ]]; then exit 0; fi

# 검사 결과: success 면 배포, failure 면 이 시도는 넘기고, 그 밖(진행 중, 취소, 시간 초과 등)은 다음 차례에 다시 본다.
runs=$(curl -fsS -m 15 -H 'Accept: application/vnd.github+json' \
  "$API/repos/$SLUG/actions/workflows/ci.yml/runs?event=push&branch=$BRANCH&head_sha=$new&per_page=1" || true)
info=$(printf '%s' "$runs" | python3 -c 'import sys,json
try:
    r=json.load(sys.stdin)["workflow_runs"]
    print(" ".join(str(x) for x in (r[0]["status"],r[0]["conclusion"],r[0]["id"],r[0]["run_attempt"])) if r else "none none - -")
except Exception:
    print("error error - -")')
read -r status conclusion run_id attempt <<<"$info"
case "$status $conclusion" in
  "completed success") ;;
  "completed failure")
    if [[ "$failed" == "$new $run_id $attempt" ]]; then touch "$D/.failed-run"; exit 0; fi
    log "${new:0:7} 검사 실패(실행 $run_id 시도 $attempt), 배포하지 않음. Actions 에서 다시 돌려 통과하면 올린다"
    echo "$new $run_id $attempt" > "$D/.failed-run"; exit 0 ;;
  *) [[ "$(cat "$D/.waiting-sha" 2>/dev/null || true)" == "$new" ]] || log "${new:0:7} 검사 기다리는 중($status $conclusion)"; echo "$new" > "$D/.waiting-sha"; exit 0 ;;
esac

[[ -d $SRC/.git ]] || git clone -q "$REPO" "$SRC"
git -C "$SRC" fetch -q origin "$BRANCH"

# 대상은 폴더마다 "실제로 올라간 커밋"(.frontend-sha / .backend-sha / .rag-sha)과 새 커밋을 비교해 정한다.
# 그래야 검사·배포에 실패해 건너뛴 커밋의 변경도 다음 커밋 때 함께 올라간다.
is_base() { [[ "$1" =~ ^[0-9a-f]{40}$ ]] && git -C "$SRC" cat-file -e "$1^{commit}" 2>/dev/null && git -C "$SRC" merge-base --is-ancestor "$1" "$new" 2>/dev/null; }
changed() { ! git -C "$SRC" diff --quiet "$1" "$new" -- "$2/" 2>/dev/null; }
need() {
  local dir=$1 sha
  sha=$(cat "$D/.$dir-sha" 2>/dev/null || true)
  if is_base "$sha"; then changed "$sha" "$dir"; return; fi
  if [[ "$dir" == backend && -n "$sha" ]]; then
    # 올라간 백엔드가 develop 에 없는 커밋(예: PR 브랜치)이면 그 커밋과 비교하지 않는다.
    # 비교하면 develop 커밋마다 백엔드가 대상이 되고, 마이그레이션 보호(더 옛 코드)에 걸려 매번 실패한다.
    # 그래서 develop 에서 backend/ 가 실제로 바뀐 경우에만 올린다.
    is_base "$last" && changed "$last" backend; return
  fi
  # 올린 적이 없거나 기준 커밋을 찾을 수 없으면 새 커밋에 그 폴더가 있을 때만 올린다.
  git -C "$SRC" cat-file -e "$new:$dir" 2>/dev/null
}
hook_ready() { [[ -f $D/hooks/$1.sh && -x $D/hooks/$1.sh ]]; }
# seed 는 마지막으로 처리를 끝낸 커밋(.seed-sha) 뒤로 backend/ 나 rag/ 가 바뀌었으면 다시 돈다.
need_seed() {
  local sha
  sha=$(cat "$D/.seed-sha" 2>/dev/null || true)
  is_base "$sha" || return 0
  changed "$sha" backend || changed "$sha" rag
}
targets=""
add() { targets="${targets:+$targets,}$1"; }
if need frontend; then add frontend; fi
if hook_ready rag && need rag; then add rag; fi
if need backend; then add backend; fi
seed_paused() { local n; n=$(cat "$D/.seed-failures" 2>/dev/null || true); [[ "$n" =~ ^[0-9]+$ ]] && (( n >= 2 )); }
# process 가 2번 연달아 실패해 멈춰 둔 동안에는 seed 를 대상에 넣지 않는다(.seed-failures 를 지우면 다음 커밋부터 다시 넣는다).
if hook_ready seed && ! seed_paused && { [[ ",$targets," == *,backend,* || ",$targets," == *,rag,* ]] || need_seed; }; then add seed; fi
if [[ -z "$targets" ]]; then log "${new:0:7} 올릴 변경 없음$(hook_ready seed && seed_paused && echo " (seed 는 멈춰 둠: .seed-failures)" || true)"; echo "$new" > "$D/.last-sha"; exit 0; fi

log "${new:0:7} 배포 시작($targets)"
if SSH_ORIGINAL_COMMAND="deploy $new $targets" "$D/deploy.sh" >/dev/null 2>&1; then
  log "${new:0:7} 배포 끝($targets)"
else
  log "${new:0:7} 배포 실패(코드 $?). logs/deploy-*-${new:0:7}.log 참고. 같은 커밋은 다시 시도하지 않고, 다음 커밋 때 다시 계산해 올린다"
fi
echo "$new" > "$D/.last-sha"
