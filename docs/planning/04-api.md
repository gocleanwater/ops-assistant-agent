# 업데이트 운영 에이전트 — API 명세서

- 작성일: 2026-12-10
- 기준: [요구사항 명세서](01-requirements.md), [기능명세서](02-functional-spec.md), [ERD](03-erd.md).
- 이 문서가 폴더 사이의 **유일한 약속**이다. 형식을 바꾸려면 이 문서를 먼저 고치고 상대(정수 ↔ 건희)에게 알린다.
- 1부는 React(frontend) ↔ Spring(backend), 2부는 Spring(backend) ↔ Python RAG 서버(rag)다. 프론트는 RAG를 직접 부르지 않는다.

## 0. 공통

### 0.1 React ↔ Spring 공통
| 항목 | 규칙 |
|---|---|
| 기본 경로 | `/api/v1` |
| 형식 | JSON, UTF-8. 필드는 `camelCase` |
| 날짜 | `YYYY-MM-DD`. 시각은 ISO 8601(`2026-12-10T09:30:00Z`) |
| 방문자 | 모든 요청에 `X-Visitor-Id` 헤더. 브라우저가 처음 만든 UUID를 `localStorage`에 두고 계속 쓴다. 헤더가 없거나 UUID 형식이 아니면 400 `VISITOR_ID_REQUIRED`. SSE는 헤더를 못 보내므로 쿼리 `?visitorId=`로 받는다 |
| 값이 없는 필드 | `null`로 내려 준다. 필드를 빼지 않는다 |
| 목록 | 페이지가 있는 목록은 `{ "items": [], "page": 0, "size": 20, "total": 0 }` |
| 가상 데이터 | 가상 데이터인 객체에는 `"synthetic": true`. 화면은 이 값으로 배지를 붙인다 |
| 리뷰 본문 | `excerpt`(앞 200자)만 준다. 전체 본문과 구글 플레이 리뷰 ID는 어떤 응답에도 없다 |

### 0.2 오류 형식
```json
{ "code": "COUNTS_CHANGED", "message": "건수가 바뀌었습니다. 다시 확인해 주세요." }
```
`message`는 화면에 그대로 보여 줄 수 있는 한국어 문장이다.

| HTTP | `code` | 언제 |
|---|---|---|
| 400 | `VISITOR_ID_REQUIRED` | 방문자 헤더 없음 |
| 400 | `INVALID_REQUEST` | 필수 값 없음, 형식 오류 |
| 400 | `LOCKED_FIELD` | 고칠 수 없는 칸을 고치려 함 |
| 400 | `REJECT_REASON_REQUIRED` | 반려인데 사유가 없음, `OTHER`인데 글이 없음 |
| 404 | `NOT_FOUND` | 없는 ID, 또는 그 방문자에게 보이지 않는 이슈 |
| 409 | `COUNTS_CHANGED` | `countsVersion`이 현재 값과 다름 |
| 409 | `ALREADY_DECIDED` | 이미 승인된 초안·항목을 다시 결정하려 함 |
| 409 | `NOT_REGISTERED` | 릴리스 노트를 등록하기 전에 준비 카드 항목을 결정하려 함 |
| 409 | `INVALID_MOVE` | 다른 앱의 이슈로 옮기려 함, 같은 이슈로 옮기려 함 |
| 500 | `INTERNAL_ERROR` | 그 밖의 서버 오류 |

### 0.3 공통 객체

**`Count`** — 전후 건수 한 줄 (마켓 하나)
```json
{
  "market": "JP",
  "before": { "related": 0, "total": 23, "versionUnknown": 0, "from": "2026-11-03", "to": "2026-11-16" },
  "after":  { "related": 10, "total": 28, "versionUnknown": 1, "from": "2026-11-17", "to": "2026-11-30" },
  "verdict": "INCREASE"
}
```
`verdict`: `INCREASE` 증가 / `NO_CHANGE` 변화 없음 / `DECREASE` 감소 / `LOW_SAMPLE` 판단 보류(표본 부족) / `OUT_OF_RANGE` 비교 불가(수집 기간 부족). `LOW_SAMPLE`, `OUT_OF_RANGE`여도 센 숫자는 그대로 준다.

**`Impact`** — 업데이트 영향
```json
{
  "baseUpdate": { "id": "UPD-livly-3.1.0", "label": "3.1.0", "baseDate": "2026-11-17", "baseDateEstimated": true },
  "counts": [ Count ],
  "overlaps": [ { "id": "UPD-livly-3.1.1", "label": "3.1.1", "baseDate": "2026-11-23" } ],
  "relatedChangeItem": { "id": "CHG-livly-3.1.0-01", "kind": "EVENT", "title": "GLL 무료 체험 이벤트 시작", "synthetic": true },
  "reason": "…",
  "evidenceInsufficient": false,
  "stale": false
}
```
- `baseUpdate`가 `null`이면 "기준 업데이트 없음"이고 `counts`는 빈 배열이다.
- `stale: true`면 방문자가 글을 옮겨 `relatedChangeItem`과 `reason`이 "정정 전 기준 · 다시 계산하지 않음"이다. `counts`는 언제나 현재 값이다.

**`ChannelCounts`**: `{ "review": 12, "inquiry": 2 }`

**`AffectedVersions`**: `[ { "version": "3.1.0", "count": 8 }, { "version": null, "count": 2 } ]` — `version: null`이 버전 미상.

**`Post`** — 글 한 건
```json
{
  "id": "R-00412", "channel": "REVIEW", "market": "JP", "lang": "ja",
  "postedOn": "2026-11-18", "rating": 1, "appVersion": "3.1.0",
  "excerpt": "…(앞 200자)…", "excerptTruncated": true,
  "synthetic": false,
  "result": "ATTACHED", "holdReason": null,
  "typeLabel": "BUG", "symptomKo": "…", "stage": "…", "reason": "…",
  "issueId": "ISS-001"
}
```
- `result`: `ATTACHED` / `NEW_ISSUE` / `HOLD` / `NOT_GROUPED` / `UNPROCESSED`. `issueId`는 방문자에게 보이는 현재 소속이다.
- INQUIRY는 `market`, `rating`, `appVersion`이 `null`이다.
- `moved: true`가 붙으면 방문자가 옮긴 글이다.

**`ClauseRef`**: `{ "id": "bug-report#M-01", "number": "M-01", "title": "기기 정보" }`

## 1부. React ↔ Spring

### 1.1 기본 정보

#### `GET /meta`
화면 위쪽 띠에 쓰는 값.
```json
{
  "demoDate": "2026-12-04",
  "banner": "앱 리뷰만 실제 데이터이고, 문의·업데이트 내용·업무 매뉴얼은 데모용 가상 데이터입니다. 실제 ENSAPIA의 기록이나 규정이 아닙니다.",
  "windowDays": 14,
  "apps": [ { "packageId": "jp.cocone.livly", "nameKo": "리블리 아일랜드", "nameJa": "リヴリーアイランド", "processed": true } ],
  "rejectReasons": [ { "code": "WRONG_ISSUE", "label": "이슈가 다름" } ]
}
```

#### `POST /visitor/reset`
그 방문자의 상태를 모두 지운다(기능명세서 4.6). 응답 204.

### 1.2 타임라인

#### `GET /apps/{packageId}/timeline`
```json
{
  "packageId": "jp.cocone.livly",
  "holdCounts": { "review": 3, "inquiry": 1 },
  "pendingPosts": [
    { "id": "Q-021", "channel": "INQUIRY", "lang": "ko", "preview": "GLL 들어가면 튕겨요", "played": false, "synthetic": true }
  ],
  "updates": [
    {
      "id": "UPD-livly-3.3.0", "kind": "VERSION", "label": "3.3.0 (예정)",
      "baseDate": "2026-12-10", "baseDateEstimated": false,
      "status": "PLANNED", "synthetic": true,
      "releaseNoteRegistered": false, "prepCardStatus": null,
      "issues": []
    },
    {
      "id": "UPD-livly-3.1.0", "kind": "VERSION", "label": "3.1.0",
      "baseDate": "2026-11-17", "baseDateEstimated": true,
      "status": "CLOSED", "synthetic": false,
      "releaseNoteRegistered": null, "prepCardStatus": null,
      "issues": [
        {
          "id": "ISS-001", "title": "타이틀 복귀 오류", "typeLabel": "BUG",
          "status": "OPEN", "empty": false, "hasSynthetic": true,
          "counts": [ Count ], "channelCounts": ChannelCounts
        }
      ]
    }
  ],
  "unboundIssues": []
}
```
- `updates`의 순서: 예정 → 기준일 늦은 순 → `status: "DATE_UNKNOWN"`인 것(이때 `baseDate: null`).
- `status`: `PLANNED` / `WATCHING` / `CLOSED` / `DATE_UNKNOWN`.
- `prepCardStatus`: 예정 업데이트에서 등록 뒤에만 `IN_PROGRESS` / `READY` / `REJECTED`.
- `issues[].counts`는 그 업데이트를 기준으로 센 값이다. `unboundIssues`는 기준 업데이트가 없는 이슈이고 `counts`가 빈 배열이다.
- `pendingPosts[].preview`는 본문 앞 40자다.

### 1.3 이슈

#### `GET /issues/{issueId}`
```json
{
  "id": "ISS-001", "packageId": "jp.cocone.livly",
  "title": "타이틀 복귀 오류", "typeLabel": "BUG",
  "origin": "FIXED", "status": "OPEN", "empty": false, "hasSynthetic": true,
  "summary": "…", "summaryStale": false,
  "impact": Impact,
  "channelCounts": ChannelCounts,
  "affectedVersions": AffectedVersions,
  "missingInfo": [
    { "infoKey": "DEVICE", "label": "기기 정보", "required": 6, "missing": 4, "clause": ClauseRef }
  ],
  "actions": [
    { "kind": "NEXT_STEP", "text": "재현되면 개발팀 전달", "clause": ClauseRef }
  ],
  "manualStale": false,
  "drafts": [
    { "id": "DRF-ISS-001-TICKET", "kind": "TICKET", "status": "PENDING" },
    { "id": "DRF-ISS-001-QUESTION", "kind": "QUESTION", "status": "PENDING" }
  ],
  "preparedBy": null,
  "resolution": null,
  "countsVersion": "c3f1…"
}
```
- `origin`: `FIXED` / `PENDING_REPLAY` / `VISITOR`. `VISITOR`면 `summary: null`, `impact.relatedChangeItem: null`, `actions: []`, `drafts: []`이고 화면은 "해석 없음(정정으로 만든 이슈)", "초안 없음(방문자가 만든 이슈)"을 보여 준다.
- `summaryStale`, `manualStale`, `impact.stale`이 `true`면 그 칸에 "정정 전 기준 · 다시 계산하지 않음"을 붙인다.
- `missingInfo[].required`가 n, `missing`이 m이다.
- `preparedBy`(2순위): 준비 카드에서 대비한 문제면 `{ "prepCardItemId": "…", "watchItem": "…" }`.
- `resolution`(2순위): 해결 확인을 했으면 `{ "memo": "…", "resolvedAt": "…" }`.

#### `GET /issues/{issueId}/posts?page=0&size=20&missingInfoKey=DEVICE`
묶인 글 목록. `size`는 20까지. `missingInfoKey`를 주면 그 정보가 `MISSING`인 글만 준다(SC-3 ③).
```json
{ "items": [ Post ], "page": 0, "size": 20, "total": 12 }
```
정렬은 날짜 늦은 순이다.

#### `GET /issues/{issueId}/snapshot?at=basis`
준비 카드의 근거로 인용된 이슈를 **고정 데이터 기준**으로 본다(방문자의 재생·정정을 적용하지 않음). 응답 형식은 `GET /issues/{issueId}`와 같고 `drafts`는 빈 배열이다. `at`은 `basis`만 받는다.

#### `GET /apps/{packageId}/holds?page=0&size=20`
보류함. 응답은 `Post` 목록이고 `result: "HOLD"`, `holdReason`이 있다.

#### `GET /apps/{packageId}/issues`
"옮기기"에서 고를 이슈 목록. 그 방문자에게 보이는 같은 앱의 이슈.
```json
{ "items": [ { "id": "ISS-001", "title": "타이틀 복귀 오류", "origin": "FIXED", "empty": false } ] }
```

#### `POST /posts/{postId}/move`
글을 옮긴다(FR-18, FR-19). 요청은 셋 중 하나다.
```json
{ "target": "ISSUE", "issueId": "ISS-002" }
{ "target": "NEW_ISSUE", "title": "새 이슈 제목" }
{ "target": "OTHER" }
```
- `OTHER`("그 외로 닫기")는 보류 글에만 쓸 수 있다. 아니면 409 `INVALID_MOVE`.
- `NEW_ISSUE`의 `title`은 1~60자.

응답 200:
```json
{
  "post": Post,
  "fromIssueId": "ISS-001",
  "toIssueId": "ISS-V-8f2a",
  "affectedIssueIds": [ "ISS-001", "ISS-V-8f2a" ]
}
```
프론트는 `affectedIssueIds`의 이슈와 타임라인을 다시 불러온다.

#### `GET /manual/clauses/{clauseId}`
조항 원문. `clauseId`의 `#`은 `%23`으로 보낸다.
```json
{ "id": "bug-report#M-01", "number": "M-01", "kind": "REQUIRED_INFO", "title": "기기 정보", "body": "…", "synthetic": true }
```

### 1.4 초안과 승인

#### `GET /drafts/{draftId}`
```json
{
  "id": "DRF-ISS-001-TICKET", "kind": "TICKET", "issueId": "ISS-001",
  "status": "PENDING",
  "editable": {
    "title": "…", "symptom": "…", "reproHints": "…",
    "severity": "HIGH", "severityReason": "…"
  },
  "locked": {
    "affectedVersions": AffectedVersions,
    "beforeAfter": [ Count ],
    "baseDateNote": "추정 출시일 기준 비교",
    "representativePosts": [ Post ],
    "relatedChangeItem": { "id": "…", "kind": "EVENT", "title": "…", "synthetic": true },
    "clauses": [ ClauseRef ]
  },
  "narrativeStale": false,
  "countsVersion": "c3f1…",
  "approval": null
}
```
- `editable`의 키는 종류마다 다르다(ERD 3.3의 `narrative`와 같음).
  - `QUESTION`: `editable: { body }`, `locked: { missingSummary: [ { infoKey, label, required, missing } ], clauses }`
  - `ANSWER`(2순위): `editable: { body, bodyKo }`, `locked: { post: Post, template: { ko, ja, jaKo } | null }`
- `narrativeStale: true`면 서술 칸이 "정정 전 기준"이다.
- `approval`은 승인·반려 기록이 있을 때:
```json
{
  "action": "APPROVE", "edited": true, "decidedAt": "2026-12-10T09:30:00Z",
  "recordLabel": "티켓 생성됨",
  "body": { "editable": { }, "locked": { } },
  "countsAtDecision": [ Count ],
  "postCountAtDecision": 12, "postCountNow": 13,
  "rejectReasonCode": null, "rejectReasonText": null
}
```
`postCountNow - postCountAtDecision`이 "승인 뒤 변경: 제보 +1건"의 숫자다.

#### `POST /drafts/{draftId}/decision`
```json
{
  "action": "APPROVE",
  "editable": { "title": "고친 제목" },
  "countsVersion": "c3f1…",
  "rejectReasonCode": null,
  "rejectReasonText": null
}
```
- `action`: `APPROVE` / `REJECT`.
- `editable`에는 고친 칸만 보낸다. 고칠 수 없는 칸이나 모르는 키가 있으면 400 `LOCKED_FIELD`. 하나라도 원본과 다르면 "수정 후 승인"으로 기록한다.
- `countsVersion`은 `GET /drafts/{id}`에서 받은 값. 현재 값과 다르면 409 `COUNTS_CHANGED`.
- `REJECT`면 `rejectReasonCode`가 필수이고 `OTHER`면 `rejectReasonText`도 필수.
- 이미 `APPROVED`면 409 `ALREADY_DECIDED`. `REJECTED`인 초안은 다시 결정할 수 있다.

응답 200: 갱신된 초안(`GET /drafts/{id}`와 같은 형식)과 `"issueStatus": "TICKET_APPROVED"`.

### 1.5 준비 카드

#### `POST /updates/{updateId}/release-note/register`
예정 업데이트의 릴리스 노트를 등록한다(FR-06). 본문 없음. 이미 등록했어도 같은 응답을 준다(FR-07).
```json
{ "prepCardId": "PRC-livly-3.3.0-r1", "runId": "RUN-prc-001", "alreadyRegistered": false }
```
프론트는 `runId`로 과정을 재생한 뒤 카드를 불러온다. 예정 업데이트가 아니면 409 `INVALID_REQUEST`.

#### `GET /updates/{updateId}/prep-card`
등록 전이면 200 `{ "registered": false }`. 등록 뒤:
```json
{
  "registered": true,
  "id": "PRC-livly-3.3.0-r1", "updateId": "UPD-livly-3.3.0", "updateLabel": "3.3.0 (예정)",
  "status": "IN_PROGRESS", "basisAt": "2026-12-10T03:00:00Z", "synthetic": true,
  "items": [
    {
      "id": "PCI-001", "seq": 1, "status": "PENDING",
      "changeItem": { "id": "…", "kind": "EVENT", "title": "유료 구역 신규 이벤트", "description": "…", "synthetic": true },
      "basisType": "PAST_ISSUE",
      "basisReason": "…",
      "observed": {
        "issue": { "id": "ISS-001", "title": "타이틀 복귀 오류" },
        "evidenceLabel": "실제 리뷰 12건",
        "counts": [ Count ],
        "channelCounts": ChannelCounts,
        "currentChannelCounts": ChannelCounts
      },
      "linkedChange": { "id": "…", "kind": "EVENT", "title": "GLL 무료 체험 이벤트 시작", "updateLabel": "3.1.0", "synthetic": true },
      "clauses": [ ClauseRef ],
      "editable": {
        "expectedInquiries": [ "…" ],
        "preCheckRequest": "…",
        "answerTemplateKo": "…", "answerTemplateJa": "…", "answerTemplateJaKo": "…",
        "watchItem": "…"
      },
      "approval": null
    }
  ]
}
```
- `basisType`: `PAST_ISSUE` 지난 이슈 / `MANUAL` 매뉴얼상 점검 / `NONE` 근거 없음: 일반 점검.
- `observed`: `PAST_ISSUE`가 아니면 `null`(화면은 "지난 이슈 기록 없음"). `counts`와 `channelCounts`는 근거 기준 시각의 값이고, `currentChannelCounts`는 그 방문자의 현재 값이다. 둘이 다르면 "근거 기준 … · 현재 …"를 보여 준다. `evidenceLabel`은 "실제 리뷰 n건" 또는 "가상 글만".
- `linkedChange`: `PAST_ISSUE`가 아니면 `null`. `MANUAL`이면 `clauses`가 연결한 변경 자리에 들어간다.
- `approval`: `{ action, edited, decidedAt, recordLabels: ["준비됨", "요청 기록됨"], body, rejectReasonCode, rejectReasonText }`.

#### `POST /prep-card-items/{itemId}/decision`
```json
{ "action": "APPROVE", "editable": { "watchItem": "고친 문장" }, "rejectReasonCode": null, "rejectReasonText": null }
```
규칙은 초안 결정과 같다. `countsVersion`은 쓰지 않는다(근거 건수가 고정 값이므로). 응답 200: 갱신된 항목과 `"cardStatus": "READY"`. 등록 전이면 409 `NOT_REGISTERED`.

#### `POST /prep-cards/{cardId}/approve-all`
아직 `PENDING`인 항목을 고치지 않고 모두 승인한다. 본문 없음. 응답 200: `GET /updates/{id}/prep-card`와 같은 형식.

### 1.6 재생

#### `POST /pending-posts/{postId}/play`
재생 대기 글의 저장된 과정을 재생한다(FR-20). 본문 없음.
```json
{ "runId": "RUN-post-Q-021", "alreadyApplied": false }
```

#### `GET /runs/{runId}/events?visitorId={uuid}` (SSE)
`Content-Type: text/event-stream`. 저장된 단계를 순서대로 보낸다. 간격은 저장된 값과 2초 중 작은 쪽.

| 이벤트 | `data` |
|---|---|
| `run.started` | `{ "runId": "…", "kind": "POST", "replay": true, "label": "저장된 실행 재생(고정 데이터 기준)", "steps": ["TYPE","CANDIDATES","GROUPING","ISSUE_UPDATE","IMPACT"] }` |
| `step.completed` | `{ "seq": 1, "step": "TYPE", "label": "유형 판단", "status": "DONE", "summary": "버그 증상 있음: …" }` |
| `run.completed` | `{ "runId": "…", "applied": true, "affectedIssueIds": ["ISS-001"], "post": Post }` |
| `run.failed` | `{ "runId": "…", "message": "재생이 끊겼습니다. 다시 눌러 주세요." }` |

- `step`과 `label`: `TYPE` 유형 판단 / `CANDIDATES` 후보 검색 / `GROUPING` 묶기 판단 / `ISSUE_UPDATE` 이슈 갱신 / `IMPACT` 영향 판단. 준비 카드: `READ_NOTE` 릴리스 노트 읽기 / `FIND_ISSUES` 지난 이슈 찾기 / `PICK_BASIS` 근거 고르기 / `BUILD_CARD` 카드 만들기.
- `status`: `DONE` / `FAILED` / `SKIPPED`. `FAILED`인 단계의 `summary`는 "이 단계를 처리하지 못했습니다. 글은 보류함으로 보냈습니다."
- 방문자 상태에 반영하는 시점은 `run.completed`를 보내기 직전이다. `applied: false`면 이미 반영된 재생이라 건수가 바뀌지 않았다는 뜻이다. 준비 카드 재생의 `run.completed`는 `{ "runId", "applied", "prepCardId" }`.
- 서버는 `run.completed` 또는 `run.failed`를 보낸 뒤 연결을 닫는다. 프론트는 자동으로 다시 연결하지 않는다.

### 1.7 해결 확인과 답변 (2순위)

#### `PUT /issues/{issueId}/resolution`
`{ "memo": "3.2.0에서 수정" }` (`memo`는 없어도 됨, 200자까지). 응답 200: `{ "issueStatus": "RESOLVED", "resolution": { "memo": "…", "resolvedAt": "…" }, "answerDraftCount": 11 }`.

#### `DELETE /issues/{issueId}/resolution`
해결 확인을 취소한다. 응답 200: `{ "issueStatus": "TICKET_APPROVED" }`.

#### `GET /issues/{issueId}/answer-drafts?page=0&size=20`
해결 확인 전이면 빈 목록. 항목은 `GET /drafts/{id}`와 같은 형식(`kind: "ANSWER"`).

#### `POST /issues/{issueId}/answer-drafts/approve-all`
`PENDING`인 답변 초안을 고치지 않고 모두 승인한다. 응답 200: `{ "approved": 9, "issueStatus": "ANSWERED" }`. 하나씩 승인할 때는 `POST /drafts/{draftId}/decision`을 쓴다.

### 1.8 요구사항 대응
| 요구사항 | 엔드포인트 |
|---|---|
| FR-01~04 | `GET /meta`, `GET /apps/{id}/timeline` |
| FR-06~11 | `POST …/release-note/register`, `GET …/prep-card`, `POST /prep-card-items/{id}/decision`, `POST /prep-cards/{id}/approve-all`, `GET /issues/{id}/snapshot` |
| FR-18~19 | `GET /apps/{id}/holds`, `GET /apps/{id}/issues`, `POST /posts/{id}/move` |
| FR-20, NFR-11 | `POST /pending-posts/{id}/play`, `GET /runs/{id}/events` |
| FR-21~29 | `GET /issues/{id}`, `GET /issues/{id}/posts`, `GET /manual/clauses/{id}` |
| FR-30, FR-32~35 | `GET /drafts/{id}`, `POST /drafts/{id}/decision` |
| FR-37 | `X-Visitor-Id`, `POST /visitor/reset` |
| FR-38~41 | 1.7 |
| NFR-04 | `Post.excerpt`, 목록 `size` 20까지, 전체 내려받기 없음 |

## 2부. Spring ↔ RAG 서버

- RAG 서버는 **검색만** 한다. 이슈, 소속, 건수, 승인을 저장하지 않는다(NFR-17).
- Spring은 이 API를 **시드 처리 때만** 부른다. 공개 화면의 요청 경로에서는 부르지 않는다(NFR-11).
- 기본 경로 `/rag/v1`. JSON, 필드는 `snake_case`(Python 쪽 관례). Spring의 어댑터가 `camelCase`로 바꾼다.
- 인증: 헤더 `X-Internal-Token`. 값은 두 서버의 환경 변수 `RAG_INTERNAL_TOKEN`. 틀리면 401.
- 시간 제한은 Spring 쪽 10초, 재시도 1회.

### 2.1 색인 입력
RAG 서버는 색인을 스스로 만든다. 입력 파일은 기능명세서 6.1과 같다.

| 색인 | 입력 | 단위 | ID |
|---|---|---|---|
| 글 | `data/private/reviews.csv`(실제 리뷰), `data/seed/inquiries.jsonl`(가상 문의) | 글 한 건 | Spring과 같은 글 ID(`R-00001`, `Q-001`) |
| 매뉴얼 | `data/seed/manual/*.md` | 조항 하나(`## M-01 …` 머리말부터 다음 머리말 전까지) | `파일#조항`(예: `bug-report#M-01`) |

- 리뷰의 글 ID는 Spring이 적재할 때 정한다. 두 서버가 같은 ID를 쓰도록 Spring이 `data/private/post-ids.csv`(`post_id, source_ref, package_id, lang`)를 내보내고 RAG가 이 파일로 ID를 붙인다. 이 파일은 저장소에 올리지 않는다.
- 재생 대기 글(`seed_role = PENDING`)은 글 색인에 **넣지 않는다.** 자기 자신이 후보로 나오지 않게 하기 위해서다.
- 색인에는 글의 패키지 ID를 함께 둔다. 검색을 앱으로 거를 때 쓴다.
- 임베딩 모델은 한국어 글로 일본어 글을, 일본어 글로 한국어 글을 찾을 수 있는 다국어 모델이어야 한다. 모델 선택은 RAG 담당이 한다.

### 2.2 `POST /rag/v1/search/posts`
비슷한 글 찾기(기능명세서 3.1의 2단계, 3.6).

요청:
```json
{
  "text": "GLL 들어가면 튕겨요",
  "package_id": "jp.cocone.livly",
  "top_k": 8,
  "exclude_post_ids": ["Q-021"]
}
```
- `text` 1~4000자. `top_k` 1~50. `exclude_post_ids`는 없어도 된다.
- `package_id`로 거른 결과만 준다. 언어로는 거르지 않는다.

응답 200:
```json
{ "results": [ { "post_id": "R-00412", "score": 0.83 } ] }
```
- `score`는 0~1, 큰 순서. 결과가 없으면 빈 배열(오류 아님).
- 본문은 돌려주지 않는다.

### 2.3 `POST /rag/v1/search/manual`
매뉴얼 조항 찾기(기능명세서 3.3, 3.6).

요청: `{ "query": "유료 구역에 들어가면 오류가 나고 타이틀로 돌아감", "top_k": 6 }`

응답 200:
```json
{ "results": [ { "clause_id": "bug-report#M-01", "score": 0.71 } ] }
```
조항 원문은 Spring이 가지고 있으므로 돌려주지 않는다.

### 2.4 `GET /rag/v1/health`
```json
{ "status": "ok", "post_count": 3231, "clause_count": 14, "embedding_model": "…", "index_built_at": "2026-12-10T02:00:00Z" }
```
Spring은 시드 처리를 시작하기 전에 이 값을 불러, `post_count`가 Spring의 색인 대상 글 수(재생 대기 글 제외)와 같고 `clause_count`가 `manual_clause` 수와 같은지 확인한다. 다르면 시드 처리를 시작하지 않는다.

### 2.5 오류
| HTTP | 본문 | 언제 |
|---|---|---|
| 400 | `{ "detail": "…" }` | 필수 값 없음, 범위 밖 |
| 401 | `{ "detail": "unauthorized" }` | 토큰 틀림 |
| 503 | `{ "detail": "index not ready" }` | 색인이 아직 없음 |

Spring은 재시도 뒤에도 실패하면 그 글을 `HOLD(PROCESS_FAILED)`로 둔다.

### 2.6 RAG 점검 테스트 (FR-15 ③, FR-27 ④)
임베딩 키가 있을 때만 도는 태그 테스트로 `rag/`에 둔다. 시드 처리 전에 한 번 돌리고 결과를 PR에 적는다.

| 사례 | 질의 | 기대 |
|---|---|---|
| 한→일 | 한국어 가상 문의 "GLL 들어가면 튕겨요" | 상위 8건 안에 "타이틀 복귀 오류"의 일본어 리뷰가 1건 이상 |
| 일→한 | "타이틀 복귀 오류"의 일본어 리뷰 1건 | 상위 8건 안에 같은 이슈의 한국어 가상 문의가 1건 이상 |
| 매뉴얼 | "버그 제보에 필요한 정보" | 상위 6건 안에 `REQUIRED_INFO` 조항이 1건 이상 |

기대 글 ID는 시드 확정표(`seed-plan.csv`)에서 "타이틀 복귀 오류"로 적은 글이다.

## 3. 스스로 정한 것

- 방문자 구분은 `X-Visitor-Id` 헤더로 한다. 쿠키를 쓰지 않는 것은 프론트와 백엔드의 도메인이 다를 때 설정이 줄기 때문이다.
- 과정 전달은 SSE다. 재생은 `POST …/play`로 `runId`를 받고 `GET /runs/{id}/events`로 듣는 두 단계다.
- 집계가 바뀐 승인 요청은 409로 거부하고 프론트가 다시 불러온다.
- 준비 카드의 근거 이슈는 `GET /issues/{id}/snapshot?at=basis`로 고정 데이터 기준 값을 따로 본다.
- Spring과 RAG가 같은 글 ID를 쓰도록 Spring이 ID 대응 파일을 내보낸다.
- Spring ↔ RAG 사이에 내부 토큰을 둔다. RAG 서버가 공개 URL로 배포되기 때문이다.
