# 서버 자동 배포

develop에 머지하면 연구실 서버가 몇 분 안에 스스로 받아 올린다. SSH로 들어갈 필요가 없다.

## 흐름
1. develop에 커밋이 들어오면 GitHub Actions의 "검사"(`.github/workflows/ci.yml`)가 돈다.
2. 서버의 cron이 1분마다 `~/deploy/poll.sh`를 부른다. develop에 새 커밋이 있고 검사가 통과했으면 `~/deploy/deploy.sh`를 부른다.
3. 폴더마다 마지막으로 실제 올라간 커밋과 비교해 바뀐 것만 올린다. 건너뛰거나 배포에 실패한 커밋의 변경도 다음 커밋 때 함께 올라간다. 순서는 늘 frontend → rag → backend → seed.
   - `frontend/`: 서버에서 빌드해 `~/deploy/web/dist`에 넣는다(재시작 없음).
   - `rag/`: 훅 `~/deploy/hooks/rag.sh`가 있을 때만. RAG 서버를 다시 만들고 색인을 다시 만든다. 실패해도 backend는 올리고 seed는 건너뛴다.
   - `backend/`: 이미지를 다시 만들어 백엔드 컨테이너를 바꾼다. 새 서버가 응답하지 않으면 이전 이미지로 되돌린다. 되돌리기는 DB 스키마를 되돌리지 않는다.
   - seed: 훅 `~/deploy/hooks/seed.sh`가 있을 때만. 마지막 시드 처리 뒤 `backend/`나 `rag/`가 바뀌었으면 `process`(못 한 글만 이어서 처리, Claude CLI 사용) → 백엔드 재시작(고정 데이터를 다시 읽게) → `verify`를 돈다.

학교 방화벽 때문에 GitHub에서 서버로 들어오는 접속은 막혀 있다. 그래서 서버가 밖으로 나가 확인하는 방식을 쓴다.

## 서버에서 볼 것
- 기록: `~/deploy/logs/poll.log`(한 줄씩), `~/deploy/logs/deploy-*.log`(배포마다)
- 마지막으로 판정을 끝낸 커밋: `~/deploy/.last-sha`
- 실제로 올라간 커밋: `~/deploy/.frontend-sha`, `~/deploy/.backend-sha`, `~/deploy/.rag-sha`
- 시드 `process`가 끝난 커밋: `~/deploy/.seed-sha`. `verify`가 실패한 커밋: `~/deploy/.seed-verify-failed`(통과하면 지워진다)
- 시드 `process` 연속 실패 횟수: `~/deploy/.seed-failures`(성공하면 지워진다)
- 검사 실패로 본 커밋과 실행 시도: `~/deploy/.failed-run`
- 예약: `crontab -l`

## 지키는 것
- 검사가 실패한 커밋은 올리지 않는다. Actions에서 다시 돌려 통과하면 올린다(실패한 커밋은 5분에 한 번 다시 확인).
- 검사가 취소되거나 시간 초과로 끝나면 실패로 보지 않고 기다린다. 다시 돌리면 그 결과를 따른다.
- 검사(`ci.yml`)는 바뀐 폴더만 돈다: frontend(린트·테스트·빌드), backend(`./gradlew test`), rag(`pytest`). 실제 외부 API를 부르는 테스트(live)는 돌리지 않는다.
- DB에 이미 적용된 마이그레이션 파일이 없는 커밋(더 옛 백엔드)은 올리지 않는다.
- 배포에 실패한 커밋은 다시 시도하지 않는다. 고친 커밋을 올리면 그때 다시 배포한다.
- 올라간 백엔드가 develop에 없는 커밋(PR 브랜치 등)이면, develop에서 `backend/`가 바뀔 때까지 백엔드는 올리지 않는다.
- 시드 `process`가 2번 연달아 실패하면 Claude 사용량을 지키려고 자동 시드 처리를 멈춘다. 원인을 고친 뒤 `~/deploy/.seed-failures`를 지우면 다시 돈다(손으로 돌릴 때는 `SEED_FORCE=1`). `verify` 실패는 Claude를 부르지 않으므로 횟수에 넣지 않는다.

## deploy.sh 종료 코드
| 코드 | 뜻 |
|---|---|
| 0 | 성공(훅이 없어 건너뛴 것, 시드가 멈춰 있어 건너뛴 것 포함) |
| 2 | 명령·커밋·대상 형식이 틀림 |
| 3 | 다른 배포가 끝나지 않음 |
| 4 | frontend 빌드 결과 없음 |
| 5 | 적용된 마이그레이션이 이 커밋에 없음(더 옛 백엔드) |
| 6 | 백엔드가 응답하지 않음(배포 뒤, 또는 시드 처리 뒤 재시작 뒤) |
| 7 | rag 훅 실패(backend는 올림, seed는 건너뜀) |
| 8 | 시드 `process` 실패 |
| 9 | 시드 `verify` 실패 |

## 훅 설치
rag·seed를 다시 시작하는 명령은 서버의 compose 구성(저장소 밖)에 따라 다르므로 서버의 훅 파일에 둔다. 훅이 없으면 그 대상은 건너뛰고 지금처럼 동작한다.
```bash
mkdir -p ~/deploy/hooks
cp deploy/hooks/rag.sh.example ~/deploy/hooks/rag.sh
cp deploy/hooks/seed.sh.example ~/deploy/hooks/seed.sh
chmod +x ~/deploy/hooks/*.sh
# 두 파일은 지금 서버의 compose.yml(seed·rag 서비스, ~/deploy/rag/Dockerfile.gpu)에 맞춰 적혀 있다. 구성이 바뀌면 함께 고친다.
```
- 훅은 `~/deploy`에서 입력 없이 돌고, `DEPLOY_DIR`, `SRC`, `SHA`를 받는다. 시간 제한은 `RAG_HOOK_TIMEOUT`(기본 1800초), `SEED_HOOK_TIMEOUT`(기본 7200초).
- 실패하면 0이 아닌 코드로 끝낸다. 비밀값은 출력하지 않는다.
- seed 훅에는 `process`와 `verify`만 둔다. `reprocess`, `reload`는 데이터를 지우는 명령이라 절대 넣지 않는다.

## 손으로 하는 것
- 훅을 처음 설치한 뒤나 `.seed-failures`를 지운 뒤에는 새 커밋이 올 때까지 아무 일도 일어나지 않는다. 바로 돌리려면 아래 "손으로 다시 올리기"의 seed 줄을 쓴다.
- `verify`가 실패하면(`.seed-verify-failed`) 자동으로 다시 돌지 않는다. 처리 결과가 확정표와 다른 것이므로 사람이 보고 정한다.
- 시드 `reprocess`, `reload`, `load`, `load-pending`
- 터널

## 재생 대기 글만 더하기 (`load-pending`)
`data/seed/inquiries.jsonl`과 `docs/planning/seed-plan.csv`에 재생 대기 글(`PENDING`)을 더한 커밋이 올라간 뒤 손으로 한 번 돌린다(기능명세서 3.5·6.1). seed 훅은 `process`·`verify`만 받으므로 자동 배포에서는 돌지 않는다. 기존 처리 결과와 방문자 상태는 지우지 않고, RAG 재색인도 필요 없다.

0) **서버 전에 로컬에서 먼저 돌려 본다.** 실제 Claude 판정이라 두 대기 글이 같은 이슈에 붙을 수 있다. 그러면 아래 "복구"처럼 방문자 상태를 지워야 하므로, 서버와 같은 상태의 로컬 DB에서 1)·2)와 `verify`를 먼저 통과시킨다.

```bash
cd ~/deploy
# 1) 새 재생 대기 글만 post 표에 넣는다. 넣은 글 ID가 로그에 찍힌다. 여러 번 돌려도 같다.
docker compose --profile seed run --rm -T seed --seed.command=load-pending 2>&1 | grep -E "Seed|ERROR|WARN"
# 2) 1)에 이어 바로: 새 글만 처리(⑤ 재생 대기 글, ⑦ 글 요약) → 백엔드 재시작 → verify
SSH_ORIGINAL_COMMAND="deploy <지금 올라간 커밋 40자> seed" SEED_FORCE=1 ~/deploy/deploy.sh
```
- 새 글은 2)의 `process`가 성공하고 백엔드가 다시 뜬 뒤에야 수집함에 보이고 재생된다. 그 전에는 목록에 없고 `play`는 404다(백엔드가 쓰는 스냅샷에 판정이 있는 글만 낸다). 1)과 2)는 이어서 돌린다.
- 2)의 `process`가 중간에 실패하면 `deploy.sh`는 백엔드를 다시 띄우지 않는다. 새 글은 계속 숨어 있으므로 화면은 안전하다. 다만 `frontend,backend` 배포처럼 백엔드가 다시 뜨면 그때까지 판정이 저장된 글은 보이므로, 2)가 성공할 때까지 백엔드 배포를 미룬다. 원인을 고쳐 2)를 다시 돌리면 판정이 없는 글부터 이어서 한다.
- 1)이 "아직 적재 전", "추가 적재는 재생 대기 글만 됩니다", "리뷰는 PENDING"으로 멈추면 DB는 그대로다. 새 초기 글이나 리뷰를 더하려면 `reload`와 재처리가 필요하므로 정수와 먼저 정한다.
- **복구: "같은 이슈에 붙는 재생 대기 글이 두 건 이상"으로 2)가 실패하면** 확정표·`inquiries.jsonl`만 고쳐서는 안 풀린다. `load-pending`은 행을 지우지 않고, `process`·`verify`는 DB의 재생 대기 글 전부를 보기 때문이다. 백엔드를 다시 띄우지 않는 한 새 글은 숨어 있으니 서두르지 않는다(복구 전까지 백엔드 배포를 미룬다). 고치려면 대기 글 선택을 바꾼 커밋을 올린 뒤 `reload`(+ RAG 재색인)와 전체 재처리를 해야 하고, 이때 방문자 상태가 모두 지워진다. 정수와 먼저 정한다. 결과를 손으로 고치지 않는다.

## 손으로 다시 올리기
```bash
SSH_ORIGINAL_COMMAND="deploy <커밋 40자> frontend,backend" ~/deploy/deploy.sh
SSH_ORIGINAL_COMMAND="deploy <커밋 40자> seed" SEED_FORCE=1 ~/deploy/deploy.sh   # 멈춘 시드 처리를 한 번 돌릴 때
```

## 검사
`bash deploy/tests/run.sh`: 서버·docker·네트워크 없이 임시 폴더에서 두 스크립트를 검사한다(`DEPLOY_DIR`, `DEPLOY_REPO`, `DEPLOY_API`로 경로를 바꾼다).

이 폴더의 `deploy.sh`와 `poll.sh`는 서버의 `~/deploy/`에 있는 것과 같은 파일이다. 여기서 고치면 서버에도 복사한다.
