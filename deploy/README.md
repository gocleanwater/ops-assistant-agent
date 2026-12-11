# 서버 자동 배포

develop에 머지하면 연구실 서버가 몇 분 안에 스스로 받아 올린다. SSH로 들어갈 필요가 없다.

## 흐름
1. develop에 커밋이 들어오면 GitHub Actions의 "검사"(`.github/workflows/ci.yml`)가 돈다.
2. 서버의 cron이 1분마다 `~/deploy/poll.sh`를 부른다. develop에 새 커밋이 있고 검사가 통과했으면 `~/deploy/deploy.sh`를 부른다.
3. `deploy.sh`는 지난 배포 뒤로 바뀐 폴더만 올린다.
   - `frontend/`: 서버에서 빌드해 `~/deploy/web/dist`에 넣는다(재시작 없음).
   - `backend/`: 이미지를 다시 만들어 백엔드 컨테이너를 바꾼다. 새 서버가 응답하지 않으면 이전 이미지로 되돌린다.
   - `rag/`와 시드 데이터는 대상이 아니다. 손으로 한다.

학교 방화벽 때문에 GitHub에서 서버로 들어오는 접속은 막혀 있다. 그래서 서버가 밖으로 나가 확인하는 방식을 쓴다.

## 서버에서 볼 것
- 기록: `~/deploy/logs/poll.log`(한 줄씩), `~/deploy/logs/deploy-*.log`(배포마다)
- 마지막으로 처리한 커밋: `~/deploy/.last-sha`
- 예약: `crontab -l`

## 지키는 것
- 검사가 실패한 커밋은 올리지 않는다.
- DB에 이미 적용된 마이그레이션 파일이 없는 커밋(더 옛 백엔드)은 올리지 않는다.
- 배포에 실패한 커밋은 다시 시도하지 않는다. 고친 커밋을 올리면 그때 다시 배포한다.

## 손으로 다시 올리기
```bash
SSH_ORIGINAL_COMMAND="deploy <커밋 40자> frontend,backend" ~/deploy/deploy.sh
```

이 폴더의 `deploy.sh`와 `poll.sh`는 서버의 `~/deploy/`에 있는 것과 같은 파일이다. 여기서 고치면 서버에도 복사한다.
