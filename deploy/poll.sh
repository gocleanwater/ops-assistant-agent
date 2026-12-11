#!/usr/bin/env bash
# 1분마다 cron 이 부른다. develop 에 새 커밋이 있고 GitHub Actions 검사(ci.yml)가 통과했으면 deploy.sh 로 올린다.
set -euo pipefail
D=/home/irv-lab/deploy
SRC=$D/src
SLUG=gocleanwater/ops-assistant-agent
REPO=https://github.com/$SLUG.git
BRANCH=develop
exec 8>"$D/.poll.lock"; flock -n 8 || exit 0
log() { echo "$(date '+%F %T') $*" >> "$D/logs/poll.log"; }
mkdir -p "$D/logs"

new=$(git ls-remote "$REPO" "refs/heads/$BRANCH" | cut -f1)
[[ "$new" =~ ^[0-9a-f]{40}$ ]] || exit 0
last=$(cat "$D/.last-sha" 2>/dev/null || true)
[[ "$new" == "$last" ]] && exit 0

# 검사 결과: success 면 배포, 실패면 이 커밋은 넘기고, 아직이면 다음 차례에 다시 본다.
runs=$(curl -fsS -m 15 -H 'Accept: application/vnd.github+json' \
  "https://api.github.com/repos/$SLUG/actions/workflows/ci.yml/runs?head_sha=$new&per_page=1" || true)
status=$(printf '%s' "$runs" | python3 -c 'import sys,json
try:
    r=json.load(sys.stdin)["workflow_runs"]
    print((r[0]["status"]+" "+str(r[0]["conclusion"])) if r else "none none")
except Exception:
    print("error error")')
case "$status" in
  "completed success") ;;
  completed*) log "${new:0:7} 검사 실패($status), 배포하지 않음"; echo "$new" > "$D/.last-sha"; exit 0 ;;
  *) [[ "$(cat "$D/.waiting-sha" 2>/dev/null || true)" == "$new" ]] || log "${new:0:7} 검사 기다리는 중($status)"; echo "$new" > "$D/.waiting-sha"; exit 0 ;;
esac

[[ -d $SRC/.git ]] || git clone -q "$REPO" "$SRC"
git -C "$SRC" fetch -q origin "$BRANCH"
targets=""
if [[ -n "$last" ]] && git -C "$SRC" cat-file -e "$last^{commit}" 2>/dev/null; then
  changed=$(git -C "$SRC" diff --name-only "$last" "$new")
  grep -q '^frontend/' <<<"$changed" && targets="frontend"
  grep -q '^backend/' <<<"$changed" && targets="${targets:+$targets,}backend"
else
  targets="frontend,backend"
fi
if [[ -z "$targets" ]]; then log "${new:0:7} frontend·backend 변경 없음"; echo "$new" > "$D/.last-sha"; exit 0; fi

log "${new:0:7} 배포 시작($targets)"
if SSH_ORIGINAL_COMMAND="deploy $new $targets" "$D/deploy.sh" >/dev/null 2>&1; then
  log "${new:0:7} 배포 끝($targets)"
else
  log "${new:0:7} 배포 실패(코드 $?). logs/deploy-*-${new:0:7}.log 참고. 같은 커밋은 다시 시도하지 않음"
fi
echo "$new" > "$D/.last-sha"
