# ops-assistant-agent GitHub 컨벤션

## 개발 규칙
- 서버별 기준 버전
  - `backend/`: Java 21, Spring Boot 4.2.0 (Gradle)
  - `rag/`: Python 3.12, FastAPI
  - `frontend/`: React + Vite + TypeScript + Tailwind
- 폴더 사이 약속(API 형식)은 `docs/planning/04-api.md` 하나만 기준으로 삼습니다. 형식을 바꾸려면 이 문서를 먼저 고치고 상대에게 알립니다.
- 비즈니스 규칙, 검증 로직, 프롬프트, 설정 값(모델 이름, 실행 한도 등)을 여러 곳에 중복 작성하지 않습니다.
- 좁은 변경은 관련 테스트를 먼저 실행하고, PR 전에는 해당 서버의 전체 테스트를 실행합니다.
  - backend: `./gradlew test` / rag: `pytest` / frontend: `npm test`
- 단위 테스트에서 실제 외부 API(Claude, 임베딩)를 호출하지 않습니다. 가짜 구현을 사용합니다.
- 민감한 값(`ANTHROPIC_API_KEY`, 임베딩 API 키 등)은 커밋하지 않고 환경 변수 또는 배포 Secret으로 관리합니다. `.env`는 커밋하지 않고 `.env.example`만 둡니다.
- 가상 데이터와 가상 문서에는 `"synthetic": true` 또는 첫 줄 안내 문구(`> 데모용 가상 데이터입니다…`)를 반드시 붙입니다.

## 이슈 규칙
- 작업 시작 전 반드시 이슈를 먼저 생성합니다.
- 이슈 제목: `[타입] 작업 내용` 형식
  - 예: `[feat] 업데이트 타임라인 조회 API`
  - 예: `[feat] 업무 매뉴얼 조항 검색 엔드포인트`
  - 예: `[fix] 글을 옮긴 뒤 이슈 건수가 다시 계산되지 않는 문제`
- 라벨: `feat` / `fix` / `refactor` / `docs` / `test` / `chore` / `data`
- 담당 영역 라벨도 함께 답니다: `backend` / `rag` / `frontend` / `planning`
- 이슈 본문에 작업 내용과 완료 조건(체크리스트)을 작성합니다.

## 브랜치 전략
- `main`: 안정 브랜치 (직접 push 금지)
- `develop`: 개발 통합 브랜치. 머지되면 연구실 서버가 자동으로 받아 배포한다(`deploy/README.md`)
- 작업 브랜치는 `develop`에서 분기합니다.

브랜치명 규칙 (`#`은 셸에서 주석으로 해석될 수 있어 브랜치명에는 쓰지 않습니다):
```
<타입>/<이슈번호>-<작업명>

feat/12-update-timeline-api
fix/34-recount-after-move
docs/8-update-centric-design
```
- `<타입>`은 커밋 타입과 같습니다(feat, fix, docs, data, refactor, test, chore 등).

## 커밋 컨벤션

| 타입 | 설명 |
|------|------|
| feat | 새로운 기능 |
| fix | 버그 수정 |
| refactor | 코드 리팩토링 |
| docs | 문서 수정 (기획 문서, README 등) |
| test | 테스트 코드 |
| chore | 빌드, 설정, 배포 변경 |
| data | 가상 데이터, 가상 규정·업무 매뉴얼 추가·수정 |

형식: `타입: 작업 내용 (#이슈번호)`

예시:
```
feat: 업데이트 타임라인 조회 API 추가 (#12)
feat: 업무 매뉴얼 조항 단위 검색 추가 (#15)
fix: 글을 옮긴 뒤 이슈 건수 다시 계산 (#34)
data: 버그 제보 처리 매뉴얼 가상 문서 추가 (#20)
```

- 커밋은 **내용별로 나눕니다.** 한 커밋에는 한 가지 변경만 담고, 서로 관계없는 변경을 한 커밋에 섞지 않습니다. 같은 이슈의 작업이어도 내용이 다르면 커밋을 나눕니다.
  - 예: 요구사항 명세서 작성 / README 진행 상황 갱신 / 규칙 문서 수정은 각각 다른 커밋
  - 예: 기능 구현 / 그 기능의 테스트 / 관계없는 오타 수정은 각각 다른 커밋
  - PR은 Squash로 합쳐지지만, 리뷰할 때 커밋 단위로 따라갈 수 있게 나눕니다. AI 도구가 커밋할 때도 같습니다.
- 커밋은 작업한 사람(정수 또는 건희)의 git 계정으로만 남깁니다. AI 도구(Claude, Codex 등)를 작성자나 `Co-Authored-By`로 넣지 않습니다.

## PR 규칙
- PR 제목: 커밋 컨벤션과 동일한 형식
  - 예: `feat: 업데이트 타임라인 조회 API 추가 (#12)`
- PR 본문은 `.github/pull_request_template.md` 양식을 따릅니다(PR을 만들면 자동으로 채워집니다).
  - 📌 작업 내용: 무엇을 왜 바꿨는지 한두 줄
  - 🔍 작업 상세: 바꾼 항목을 체크리스트로
  - 🧪 테스트 결과: 실행한 명령과 결과. 실패한 테스트가 있으면 개수와 원인을 그대로 적습니다. 화면 변경은 스크린샷
  - 🗨 기타 참고 사항: 관련 이슈 번호(`closes #12`), 빠뜨린 것과 이유, API 형식을 바꿨다면 `docs/planning/04-api.md` 변경 여부
- PR 본문에 AI 생성 문구를 붙이지 않습니다.
- 승인 없이 본인이 머지할 수 있습니다(해커톤 기간, 2인 팀). 다른 사람 폴더를 건드렸거나 `docs/planning/04-api.md`를 바꿨다면 머지 전에 상대에게 알립니다.
- 머지 방식: Squash and Merge
- 머지 후 작업 브랜치는 삭제합니다.
- 작업 PR: 작업 브랜치 → `develop`.
- `develop` → `main` PR은 안정 시점에만 만듭니다. 배포는 `develop` 머지로 이뤄지므로 이 PR이 배포를 일으키지 않습니다.

## 코드 컨벤션

### 공통
- 매직 넘버와 하드코딩 문자열은 상수 또는 설정 파일로 뺍니다.
- UI 문구와 문서는 한국어, 코드 식별자는 영어로 씁니다.

### backend (Java / Spring)
- 클래스명은 PascalCase를 사용합니다.
  - 예: UpdateTimelineController, IssueGroupingService
- 메서드명과 변수명은 camelCase를 사용합니다.
  - 예: countBeforeAfter(), issueId
- 상수는 UPPER_SNAKE_CASE를 사용합니다.
  - 예: WINDOW_DAYS
- 패키지명은 소문자로, 기능(도메인)별로 나눕니다.
  - 예: com.opsassistant.issue, com.opsassistant.prepcard
- Controller, Service, Repository 계층을 분리합니다.
- 외부 시스템(Claude API, RAG 서버)은 포트(인터페이스) 뒤에서만 호출하고, 구현은 어댑터로 분리합니다.
- DTO는 Request/Response를 분리해서 작성합니다.
  - 예: ApprovalRequest, IssueCardResponse
- 도메인 객체를 API 응답으로 직접 반환하지 않습니다.

### rag (Python)
- PEP 8을 따릅니다. 함수·변수는 snake_case, 클래스는 PascalCase, 상수는 UPPER_SNAKE_CASE.
  - 예: search_manual_clauses(), ManualClause, TOP_K
- 요청·응답 모델은 Pydantic 모델로 정의하고 `04-api.md`와 필드 이름을 맞춥니다.

### frontend (TypeScript / React)
- 컴포넌트와 타입은 PascalCase, 함수·변수는 camelCase.
  - 예: UpdateTimeline.tsx, IssueCard, openIssue()
- API 호출은 `src/api/`에만 둡니다. 컴포넌트에서 fetch를 직접 부르지 않습니다.
- API 타입은 `04-api.md`와 같은 이름을 씁니다.

## 작업 전 동기화 규칙
- 작업 시작 전 `develop` 브랜치를 최신 상태로 pull 합니다.
- 작업 브랜치 생성 전 반드시 최신 `develop`에서 분기합니다.
- PR 생성 전 `develop`의 최신 변경사항을 반영합니다.

```
git checkout develop
git pull origin develop
git checkout -b feat/12-update-timeline-api
```
