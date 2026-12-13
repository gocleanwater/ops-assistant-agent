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
| 목록 | 페이지가 있는 목록은 `{ "items": [], "page": 0, "size": 20, "total": 0 }`. `page`는 0부터, `size`는 1~20(생략하면 20). 20을 넘으면 20으로 줄여 응답하고 응답의 `size`에 실제 값을 적는다. 음수이거나 숫자가 아니면 400 `INVALID_REQUEST`. 글이 담기는 모든 목록(`issues/{id}/posts`, `holds`, `ungrouped`, `not-grouped`, `answer-drafts`)에 적용한다 |
| 가상 데이터 | 가상 데이터인 객체에는 `"synthetic": true`. 화면은 이 값으로 배지를 붙인다 |
| 리뷰 본문 | `excerpt`(앞 200자)만 준다. 전체 본문과 구글 플레이 리뷰 ID는 어떤 응답에도 없다 |

### 0.2 오류 형식
```json
{ "code": "COUNTS_CHANGED", "message": "건수가 바뀌었습니다. 다시 확인해 주세요." }
```
`message`는 화면에 그대로 보여 줄 수 있는 한국어 문장이다.

| HTTP | `code` | 언제 |
|---|---|---|
| 400 | `VISITOR_ID_REQUIRED` | 방문자 헤더가 없거나 표준 UUID 형식(8-4-4-4-12)이 아님. 쿼리 `?visitorId=`는 SSE 경로에서만 받는다 |
| 400 | `INVALID_REQUEST` | 필수 값 없음, 형식 오류, 허용하지 않는 쿼리 값(`at`, `missingInfoKey`, `page`, `size`), 그 경로가 받지 않는 HTTP 메서드 |
| 400 | `LOCKED_FIELD` | 고칠 수 없는 칸을 고치려 함 |
| 400 | `REJECT_REASON_REQUIRED` | 반려인데 사유가 없음, `OTHER`인데 글이 없음 |
| 404 | `NOT_FOUND` | 없는 ID, 또는 그 방문자에게 보이지 않는 이슈·글(그 이슈의 초안, 이동 대상, 해결 확인 포함) |
| 409 | `COUNTS_CHANGED` | `countsVersion`이 현재 값과 다름 |
| 409 | `ALREADY_DECIDED` | 이미 승인된 초안·항목을 다시 결정하려 함 |
| 409 | `NOT_REGISTERED` | 릴리스 노트 등록이 기록되기 전에 준비 카드 항목을 결정하거나 모두 승인하려 함 |
| 409 | `NOT_RESOLVED` | 해결 확인 전이거나 취소된 이슈의 답변 초안을 결정하려 함 |
| 409 | `INVALID_MOVE` | 다른 앱의 이슈로 옮기려 함, 같은 이슈로 옮기려 함, 보류 글이 아닌 글을 "그 외로 닫기" 하려 함 |
| 500 | `INTERNAL_ERROR` | 그 밖의 서버 오류 |

### 0.3 공통 객체

**`Count`** — 전후 건수 한 줄 (마켓 하나)
```json
{
  "market": "JP",
  "before": { "related": 0, "total": 23, "versionUnknown": 0, "from": "2026-11-03", "to": "2026-11-16" },
  "after":  { "related": 7, "total": 28, "versionUnknown": 1, "from": "2026-11-17", "to": "2026-11-30" },
  "verdict": "INCREASE",
  "outOfRangeReason": null
}
```
`verdict`: `INCREASE` 증가 / `NO_CHANGE` 변화 없음 / `DECREASE` 감소 / `LOW_SAMPLE` 판단 보류(표본 부족) / `OUT_OF_RANGE` 비교 불가. `LOW_SAMPLE`, `OUT_OF_RANGE`여도 센 숫자는 그대로 준다.
`outOfRangeReason`: `verdict`가 `OUT_OF_RANGE`일 때 `COLLECTION` 수집 기간 부족 / `PROCESSING` 처리 범위 밖(요구사항 C-6), 그 밖은 null. 화면은 "비교 불가(수집 기간 부족)" / "비교 불가(처리 범위 밖)"으로 보여 준다.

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
- `counts`에는 그 앱의 마켓(`app_market`)마다 한 줄씩 넣는다(관련 리뷰가 0건인 마켓 포함). 순서는 JP, KR. `Count`가 실리는 다른 칸(타임라인의 `issues[].counts`, 티켓의 `beforeAfter`, 준비 카드의 `counts`·`currentCounts`)도 같다.
- `stale: true`면 방문자가 글을 옮겨 `relatedChangeItem`과 `reason`이 "정정 전 기준 · 다시 계산하지 않음"이다. `counts`는 언제나 현재 값이다.
- `baseDateEstimated: true`면 기준일 옆에 "추정 출시일(첫 리뷰 기준)"을 붙인다. 티켓과 준비 카드의 `baseUpdate`도 같다(FR-02).

**`ChannelCounts`**: `{ "review": 12, "inquiry": 2 }`

**`AffectedVersions`**: `[ { "version": "3.1.0", "count": 8 }, { "version": null, "count": 2 } ]` — `version: null`이 버전 미상.

**`Post`** — 글 한 건
```json
{
  "id": "R-00412", "channel": "REVIEW", "market": "JP", "lang": "ja",
  "postedOn": "2026-11-18", "rating": 1, "appVersion": "3.1.0",
  "excerpt": "…(앞 200자)…", "excerptTruncated": true, "excerptKo": null,
  "synthetic": false,
  "result": "ATTACHED", "holdReason": null,
  "typeLabel": "BUG", "symptomKo": "…", "stage": "…", "reason": "…",
  "urgency": "HIGH", "urgencyReason": "…",
  "issueId": "ISS-001", "moved": false,
  "summary": { "ko": "…", "ja": "…", "en": "…" }
}
```
- `result`: `ATTACHED` / `NEW_ISSUE` / `HOLD` / `NOT_GROUPED` / `UNPROCESSED`. `result`, `holdReason`, `issueId`는 모두 그 방문자 기준 현재 상태다. 이슈로 옮기면(기존·새 이슈) `ATTACHED`·`holdReason: null`, "그 외로 닫기"면 `NOT_GROUPED`·`issueId: null`. `reason`은 방문자에게 반영된 판정의 원래 이유이고(시드 처리 결과가 `ATTACHED`·`NEW_ISSUE`면 비어 있지 않다. 묶기 판단까지 가지 않은 글은 `null`), 화면은 옮긴 글의 소속 이유 자리에 "운영자가 옮김"을 보여 준다.
- `holdReason`: `result`가 `HOLD`일 때 `SYMPTOM_UNKNOWN` 증상 불명 / `STAGE_UNKNOWN` 발생 단계 불명 / `APP_UNKNOWN` 앱 불명 / `INVALID_OUTPUT` 출력 검증 실패 / `PROCESS_FAILED` 처리 실패 / `NEW_ISSUE_CANDIDATE` 새 이슈 후보로 판단, 사람 확인 필요 중 하나이고, 그 밖은 null이다. 화면은 보류함에서 이 한국어 이름을 보여 준다(FR-18). `APP_UNKNOWN`은 3순위 직접 입력(CUSTOM)에서만 생기고 1순위에서는 나오지 않는다.
- `typeLabel`(글): `BUG` 버그 / `ACCOUNT` 계정·정지 / `REPORT` 신고 관련 / `OTHER` 그 외. 1단계 값이 저장되지 않은 글(`PROCESS_FAILED`, 유형이 목록 밖이었던 `INVALID_OUTPUT`, `UNPROCESSED`)은 null이고 화면은 "유형 없음". `symptomKo`는 버그 증상이 "있음"일 때만, `stage`는 3단계까지 간 글에만 있고 그 밖은 null. 버그 증상이 없어 묶지 않은 `NOT_GROUPED` 글은 `symptomKo`·`stage`·`reason`이 null이다. 방문자가 "그 외로 닫기" 한 보류 글은 시드 처리 때의 `symptomKo`·`stage`·`reason`을 그대로 두고 `moved: true`다. 두 경우 모두 `issueId`는 null이다.
- `urgency`: `HIGH` 긴급 높음 / `NORMAL` 보통 / `LOW` 낮음. 시드 또는 실시간 처리에서 정한 글의 긴급도이고 방문자가 글을 옮겨도 바뀌지 않는다. 표시와 정렬에만 쓴다. null인 글: `PROCESS_FAILED` 보류 글, 긴급도 값이 목록 밖이었던 글, `UNPROCESSED` 글. 그 밖에는 값이 있다. 긴급도 값이 목록 밖이거나 비어도 글은 보류되지 않고 나머지 결과는 그대로다. null이면 화면은 "긴급도 없음"으로 보여 준다. `urgencyReason`은 글의 언어와 관계없이 한국어 한 문장이고 null일 수 있다(FR-48).
- INQUIRY는 `market`, `rating`, `appVersion`이 `null`이다.
- `moved`(boolean)는 방문자가 옮긴 글이면 true, 아니면 false.
- `excerptKo`(2순위): 일본어 글이고 번역이 있으면 발췌의 한국어 기계 번역, 아니면 null. 화면은 원문 아래에 "기계 번역" 표시와 함께 보인다.
- `summary`: 저장된 글 요약이 있으면 `{ "ko": string, "ja": string, "en": string }`, 없으면 `null`(FR-42). 글쓴이가 무엇을 말하는지를 한두 문장으로 옮긴 것으로, 시드 처리 때 언어마다 만들어 둔 값이다(각 1~400자). 방문자가 글을 옮겨도 바뀌지 않는다. `null`인 글: 처리하지 않은 글(`UNPROCESSED`)과 요약 생성이 실패한 글. 화면은 원문 아래에 화면 언어의 값을 보여 주고, 화면 언어가 글의 `lang`과 다르면 "기계 번역" 표시를 붙인다. `null`이면 요약 줄을 보이지 않는다.

**`ClauseRef`**: `{ "id": "bug-report#M-01", "number": "M-01", "title": "기기 정보", "synthetic": true }`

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
  "ungroupedHighCounts": { "review": 2, "inquiry": 0 },
  "notGroupedCounts": { "review": 7, "inquiry": 2 },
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
          "id": "ISS-001", "title": "타이틀 복귀 오류", "typeLabel": "BUG", "urgency": "HIGH",
          "status": "OPEN", "empty": false, "hasSynthetic": true,
          "counts": [ Count ], "channelCounts": ChannelCounts
        }
      ]
    }
  ],
  "unboundIssues": []
}
```
- `updates`의 순서: 예정 → 기준일 늦은 순 → `status: "DATE_UNKNOWN"`인 것(이때 `baseDate: null`). 기준일이 같거나 둘 다 `DATE_UNKNOWN`이면 업데이트 ID 순.
- `status`: `PLANNED` / `WATCHING` / `CLOSED` / `DATE_UNKNOWN`.
- `releaseNoteRegistered`: `PLANNED` 업데이트에서만 true/false, 그 밖은 null. `prepCardStatus`: 예정 업데이트에서 등록 뒤에만 `IN_PROGRESS` / `READY` / `REJECTED`, 그 밖은 null.
- `issues[].counts`는 그 업데이트를 기준으로 센 값이다. `unboundIssues`는 기준 업데이트가 없는 이슈이고 `counts`가 빈 배열이다.
- `pendingPosts[].preview`는 본문 앞 40자다.
- `holdCounts`: 그 방문자에게 `HOLD`로 보이는 글의 채널별 건수다. `review + inquiry`는 `GET /apps/{id}/holds`의 `total`과 같다.
- `ungroupedHighCounts`: 그 방문자에게 `NOT_GROUPED`로 보이는 글 중 `urgency = HIGH`인 글의 채널별 건수다. 버그 증상이 없어 이슈에 넣지 않은 글과 방문자가 보류함에서 "그 외로 닫기" 한 글이 모두 들어간다. `UNPROCESSED` 글과 재생하지 않은 재생 대기 글은 들어가지 않는다. `review + inquiry`는 `GET /apps/{id}/ungrouped`의 `total`과 같다. 화면은 "긴급 높음(묶이지 않음): 리뷰 n · 문의 n"으로 보여 준다(FR-48). 줄일 첫 후보다(요구사항 1.2).
- `notGroupedCounts`: 그 방문자에게 `NOT_GROUPED`로 보이는 글 전부의 채널별 건수다. 긴급도와 상관없고, 버그 증상이 없어 이슈에 넣지 않은 글과 방문자가 보류함에서 "그 외로 닫기" 한 글이 모두 들어간다. `UNPROCESSED` 글과 재생하지 않은 재생 대기 글은 들어가지 않는다. `review + inquiry`는 `GET /apps/{id}/not-grouped`의 `total`과 같고, 항상 `ungroupedHighCounts`의 같은 채널 값 이상이다. 화면은 보류함의 "묶지 않은 글" 탭 옆에 "리뷰 n · 문의 n"으로 보여 준다(FR-48, D-36).
- `issues[].urgency`: 그 방문자에게 보이는 묶인 글의 `urgency` 중 가장 높은 값. 글이 0건이거나 값이 있는 글이 없으면 null이고 화면은 "긴급도 없음".
- `issues`와 `unboundIssues`의 순서: 긴급도 순위(`HIGH` > `NORMAL` > `LOW` > null) → 그 방문자에게 보이는 글 수 많은 순 → 이슈 ID 순. 글 수는 `channelCounts.review + channelCounts.inquiry`. 긴급도는 순위 숫자로 바꿔 비교한다(글자순 정렬 아님). 프론트는 받은 순서대로 그리고 다시 정렬하지 않는다. `updates`의 순서는 위와 같이 기준일 순 그대로다.

### 1.3 이슈

#### `GET /issues/{issueId}`
```json
{
  "id": "ISS-001", "packageId": "jp.cocone.livly",
  "title": "타이틀 복귀 오류", "typeLabel": "BUG", "urgency": "HIGH",
  "origin": "FIXED", "status": "OPEN", "empty": false, "hasSynthetic": true,
  "summary": "…", "summaryStale": false,
  "impact": Impact,
  "channelCounts": ChannelCounts,
  "affectedVersions": AffectedVersions,
  "missingInfo": [
    { "infoKey": "DEVICE", "label": "기기 정보", "required": 6, "missing": 4, "clause": ClauseRef }
  ],
  "actions": [
    { "kind": "NEXT_STEP", "text": "…", "clause": ClauseRef, "owner": "개발팀", "due": null, "done": null }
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
- `origin`: `FIXED` / `PENDING_REPLAY` / `VISITOR`. `VISITOR`면 `summary: null`, `impact.relatedChangeItem`·`impact.reason`·`impact.evidenceInsufficient`가 null, `actions: []`, `drafts: []`이고 화면은 "해석 없음(정정으로 만든 이슈)", "초안 없음(방문자가 만든 이슈)"을 보여 준다.
- `summaryStale`, `manualStale`, `impact.stale`이 `true`면 그 칸에 "정정 전 기준 · 다시 계산하지 않음"을 붙인다. 이슈의 현재 소속 글 집합이 (고정 소속 + 그 방문자의 재생 반영) 집합과 다르면 true다. 옮긴 기록이 있어도 집합이 같으면 false다. 방문자가 만든 이슈(`origin: VISITOR`)는 비교할 고정 기준이 없으므로 항상 false다.
- `typeLabel`은 1순위에서 항상 `BUG`.
- `urgency`: 그 방문자에게 보이는 묶인 글의 `urgency` 중 가장 높은 값(`HIGH` > `NORMAL` > `LOW`). Spring이 요청 때마다 세고, 글이 없거나 값이 있는 글이 없으면 null이고 화면은 "긴급도 없음"이다. `countsVersion`에는 들어가지 않는다(FR-48).
- `missingInfo[].required`가 n, `missing`이 m이다.
- `actions[]`의 `owner`·`due`·`done`이 null이면 화면은 그 칸에 "확인된 정보 없음"을 보여 준다(FR-29).
- `preparedBy`(2순위): 준비 카드에서 대비한 문제면 `{ "prepCardItemId": "…", "watchItem": "…" }`. 1순위에서는 항상 null.
- `resolution`(2순위): 해결 확인을 했으면 `{ "memo": "…", "resolvedAt": "…" }`.

#### `GET /issues/{issueId}/posts?page=0&size=20&missingInfoKey=DEVICE`
묶인 글 목록. `size`는 20까지. `missingInfoKey`를 주면 그 정보의 대상 글 중 확인됨이 아닌 글만 준다. 확인됨 조건은 `missingInfo[].missing`을 셀 때와 같다(기능명세서 3.3 4번: `APP_VERSION`은 REVIEW의 `appVersion`이 있으면 확인됨, 그 밖에는 확인 결과가 `CONFIRMED`일 때만 확인됨)(SC-3 ③). `at`을 생략하면 방문자의 현재 소속(재생·정정 적용)으로 목록을 만들며, 이슈 상세의 `missingInfo[].missing`(m)과 같은 기준이다. 일반 이슈 상세에서 빠진 정보 숫자를 누르면 `?missingInfoKey=DEVICE`처럼 `at` 없이 부른다. `at=basis`면 고정 데이터의 초기 소속으로 목록을 만든다(재생·정정 적용 안 함). 이 값은 준비 카드에서 연 근거 이슈 화면(`GET /issues/{id}/snapshot?at=basis`)에서만 쓰고, 그때는 `?missingInfoKey=DEVICE&at=basis`로 부른다.
```json
{ "items": [ Post ], "page": 0, "size": 20, "total": 12 }
```
정렬은 날짜 늦은 순, 같으면 글 ID 오름차순이다.

#### `GET /issues/{issueId}/snapshot?at=basis`
준비 카드의 근거로 인용된 이슈를 **고정 데이터 기준**으로 본다(방문자의 재생·정정을 적용하지 않음). 응답 형식은 `GET /issues/{issueId}`와 같고 `drafts`는 빈 배열이다. `at`은 `basis`만 받는다.
`urgency`, `summary`, `impact`, `channelCounts`, `affectedVersions`, `missingInfo`는 고정 데이터의 초기 소속으로 센 값이고 `summaryStale`·`manualStale`·`impact.stale`은 false다. `status`는 방문자의 현재 값이다. `countsVersion`은 null이다. `at=basis` 글 목록의 `Post`는 `result`·`holdReason`·`issueId`가 고정 데이터 값이고 `moved`는 항상 false다.
글 목록은 `GET /issues/{id}/posts?at=basis`로 부른다.

#### `GET /apps/{packageId}/holds?page=0&size=20`
보류함. 응답은 `Post` 목록이고 `result: "HOLD"`, `holdReason`이 있다. 정렬은 긴급도 순위(`HIGH` > `NORMAL` > `LOW` > null) → 날짜 늦은 순 → 글 ID 오름차순이다.

#### `GET /apps/{packageId}/ungrouped?page=0&size=20`
긴급 높음인 묶이지 않은 글 목록(FR-48). 화면 이름은 "긴급 높음(묶이지 않음)"이고 줄일 첫 후보다(요구사항 1.2). 그 방문자에게 `result: "NOT_GROUPED"`로 보이는 글 중 `urgency = HIGH`인 글의 `Post` 목록이다(버그 증상이 없어 이슈에 넣지 않은 글과 방문자가 보류함에서 "그 외로 닫기" 한 글). 항상 `HIGH`인 글만 주고 긴급도를 고르는 쿼리는 없다. 긴급도와 상관없이 묶이지 않은 글 전체는 `GET /apps/{packageId}/not-grouped`로 본다. `UNPROCESSED` 글과 재생하지 않은 재생 대기 글은 들어가지 않는다.
```json
{ "items": [ Post ], "page": 0, "size": 20, "total": 2 }
```
- `total`은 타임라인의 `ungroupedHighCounts.review + inquiry`와 같다.
- 없는 `packageId`는 404 `NOT_FOUND`, 처리하지 않는 앱은 200에 빈 목록.
- 방문자가 닫은 글은 `moved: true`.
- 정렬은 보류함과 같다.
- 보기 전용이다. 이 목록의 글은 옮길 수 없고(`POST /posts/{id}/move`는 404), 닫은 글은 `POST /visitor/reset`("처음으로 되돌리기")으로만 보류함에 돌아온다. 리뷰 본문 규칙은 0.1과 같다.

#### `GET /apps/{packageId}/not-grouped?page=0&size=20`
묶이지 않은 글 전체 목록(FR-48, D-36). 화면은 보류함의 "묶지 않은 글" 탭이다. 그 방문자에게 `result: "NOT_GROUPED"`로 보이는 글 전부의 `Post` 목록이고 긴급도와 상관없다(버그 증상이 없어 이슈에 넣지 않은 글과 방문자가 보류함에서 "그 외로 닫기" 한 글). 긴급도를 고르는 쿼리는 없다. `UNPROCESSED` 글과 재생하지 않은 재생 대기 글은 들어가지 않는다.
```json
{ "items": [ Post ], "page": 0, "size": 20, "total": 9 }
```
- 응답 형식은 `GET /apps/{packageId}/ungrouped`와 같다. 이 목록의 `urgency = HIGH`인 글이 `ungrouped` 목록이다.
- `total`은 타임라인의 `notGroupedCounts.review + inquiry`와 같다.
- 없는 `packageId`는 404 `NOT_FOUND`, 처리하지 않는 앱은 200에 빈 목록.
- 방문자가 닫은 글은 `moved: true`.
- 정렬은 보류함과 같다(긴급도 순위 `HIGH` > `NORMAL` > `LOW` > null → 날짜 늦은 순 → 글 ID 오름차순).
- 보기 전용이다. 옮기기와 되돌리기 규칙, 리뷰 본문 규칙은 `ungrouped`와 같다(본문 앞 200자, 한 번에 20건, NFR-04).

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
- 옮길 수 있는 글은 그 방문자에게 보이는 이슈에 속한 글이나 보류함의 글뿐이다(기능명세서 4.1). 그 밖의 글(`UNPROCESSED`, `NOT_GROUPED`, 재생하지 않은 재생 대기 글)이나 없는 글이면 404 `NOT_FOUND`이고 상태를 바꾸지 않으며 `Post`를 돌려주지 않는다. 목적지 이슈가 그 방문자에게 보이지 않아도 404.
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
    "baseUpdate": { "id", "label", "baseDate", "baseDateEstimated" },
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
- `locked.representativePosts`(3건까지)와 `ANSWER`의 `locked.post`, `approval.body.locked` 안의 글은 모두 `Post` 형식이며 0.1의 리뷰 본문 규칙(발췌 200자, 원본 리뷰 ID 없음)을 따른다. 이 칸들은 그 이슈에 딸린 보기로, NFR-04의 이슈 목록 범위에 든다.
- `narrativeStale: true`면 서술 칸이 "정정 전 기준"이다.
- `approval`은 승인·반려 기록이 있을 때:
```json
{
  "action": "APPROVE", "edited": true, "decidedAt": "2026-12-10T09:30:00Z",
  "recordLabel": "티켓 생성됨",
  "body": { "editable": { }, "locked": { } },
  "countsAtDecision": [ Count ],
  "channelCountsAtDecision": ChannelCounts,
  "postCountAtDecision": 12, "postCountNow": 13,
  "rejectReasonCode": null, "rejectReasonText": null
}
```
`channelCountsAtDecision`은 승인 기록에 복사된 채널별 건수다(ERD 4장 `approval_record.counts_snapshot`). 현재 값은 `GET /issues/{issueId}`의 `channelCounts`를 쓴다. 화면의 '가상 문의 승인 당시 n건 · 현재 m건'은 `channelCountsAtDecision.inquiry`와 현재 `channelCounts.inquiry`로 만든다. 초안의 승인 기록에는 항상 값이 있다(준비 카드 항목의 승인 기록은 1.5의 `approval`로 내려가고 이 칸이 없다).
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
- `rejectReasonText`는 500자까지다. 넘으면 400 `INVALID_REQUEST`.
- `editable`의 문자열 값은 칸마다 4000자까지다. 넘으면 400 `INVALID_REQUEST`.
- 이미 `APPROVED`면 409 `ALREADY_DECIDED`. `REJECTED`인 초안은 다시 결정할 수 있다.
- `ANSWER` 초안은 이슈가 `RESOLVED`·`ANSWERED`가 아니면 409 `NOT_RESOLVED`.
- 해결 확인을 한 번도 하지 않은 이슈의 ANSWER 초안은 `GET /drafts/{id}`도 404 `NOT_FOUND`.
- `ANSWER` 초안은 `GET /drafts/{id}`와 결정 모두에서, 초안의 (`issueId`, `postId`)가 그 방문자의 현재 소속과 같은지 먼저 확인한다. 다르면(다른 이슈로 옮겨 갔거나 그 외로 닫힌 글) 404 `NOT_FOUND`이고 승인 기록을 만들지 않는다(D-29).

응답 200: `{ "draft": <GET /drafts/{id}와 같은 객체>, "issueStatus": "OPEN" }`. `issueStatus`는 결정을 반영한 뒤 그 방문자 기준으로 다시 계산한 이슈 상태다(기능명세서 2.3). 예: 티켓 승인 → `TICKET_APPROVED`, 티켓 반려·확인 질문 결정 → 이전 상태 그대로, 마지막 답변 초안 결정 → `ANSWERED`.

### 1.5 준비 카드

#### `POST /updates/{updateId}/release-note/register`
재생할 `runId`와 카드 ID를 돌려준다(FR-06). 이 요청만으로는 등록이 기록되지 않는다. `(방문자, 업데이트)` 등록은 이 `runId`의 SSE가 마지막 단계를 보낸 뒤 `run.completed` 직전에 한 번만 기록된다(기능명세서 4.5). 마지막 단계를 보내기 전에 연결이 끊기면 등록되지 않는다. 등록을 커밋한 뒤 `run.completed`가 도착하기 전에 끊길 수도 있으므로, 프론트는 타임라인의 `releaseNoteRegistered`로 등록 여부를 확인한다. 본문 없음. 이미 등록했어도 같은 응답을 준다(FR-07).
```json
{ "prepCardId": "PRC-livly-3.3.0-r1", "runId": "RUN-PRC-livly-3.3.0-r1", "alreadyRegistered": false }
```
- `alreadyRegistered`: 이미 등록이 기록된 방문자면 true.
- 등록이 기록되기 전에는 `GET …/prep-card`가 `{ registered: false }`, 항목 결정과 `approve-all`은 409 `NOT_REGISTERED`.

프론트는 `runId`로 과정을 재생한 뒤 카드를 불러온다. 예정 업데이트가 아니면 400 `INVALID_REQUEST`.

#### `GET /updates/{updateId}/prep-card`
등록 전이면 200 `{ "registered": false }`. 등록 뒤:
```json
{
  "registered": true,
  "id": "PRC-livly-3.3.0-r1", "updateId": "UPD-livly-3.3.0", "updateLabel": "3.3.0 (예정)",
  "status": "IN_PROGRESS", "basisAt": "2026-12-10T03:00:00Z", "synthetic": true,
  "items": [
    {
      "id": "PCI-livly-3.3.0-r1-01", "seq": 1, "status": "PENDING",
      "changeItem": { "id": "…", "kind": "EVENT", "title": "유료 구역 신규 이벤트", "description": "…", "synthetic": true },
      "basisType": "PAST_ISSUE",
      "basisReason": "…",
      "observed": {
        "issue": { "id": "ISS-001", "title": "타이틀 복귀 오류" },
        "evidenceLabel": "실제 리뷰 12건",
        "baseUpdate": { "id", "label", "baseDate", "baseDateEstimated" },
        "counts": [ Count ],
        "currentCounts": [ Count ],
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
- `observed`: `PAST_ISSUE`가 아니면 `null`(화면은 "지난 이슈 기록 없음"). `baseUpdate`는 근거 기준 시각의 기준 업데이트다. `counts`·`channelCounts`는 근거 기준 시각의 값이다. `currentCounts`·`currentChannelCounts`는 `baseUpdate`를 고정한 채 방문자의 현재 소속으로 다시 센 값이다. 다르면 "근거 기준 5/28 · 정정 뒤 현재 6/28"을 보여 준다. `evidenceLabel`은 "실제 리뷰 n건" 또는 "가상 글만".
- `linkedChange`: `PAST_ISSUE`가 아니면 `null`. `PAST_ISSUE`여도 근거 이슈에 관련 가능성 항목이 없으면 null이고 화면은 "연결한 변경 없음". `MANUAL`이면 `clauses`가 연결한 변경 자리에 들어간다.
- `approval`: `{ action, edited, decidedAt, recordLabels: ["준비됨", "요청 기록됨"], body, rejectReasonCode, rejectReasonText }`.

#### `POST /prep-card-items/{itemId}/decision`
```json
{ "action": "APPROVE", "editable": { "watchItem": "고친 문장" }, "rejectReasonCode": null, "rejectReasonText": null }
```
규칙은 초안 결정과 같다. `rejectReasonText`는 500자까지, `editable`의 문자열 값은 칸마다(`expectedInquiries`는 항목마다) 4000자까지이고 넘으면 400 `INVALID_REQUEST`. `countsVersion`은 쓰지 않는다(근거 건수가 고정 값이므로). 응답 200: `{ "item": <prep-card items[] 한 개와 같은 객체>, "cardStatus": "IN_PROGRESS" }`. `cardStatus`는 결정 뒤 계산한 카드 상태다. 등록 전이면 409 `NOT_REGISTERED`.

#### `POST /prep-cards/{cardId}/approve-all`
아직 `PENDING`인 항목을 고치지 않고 모두 승인한다. 본문 없음. 응답 200: `GET /updates/{id}/prep-card`와 같은 형식. 등록 전이면 409 `NOT_REGISTERED`.

### 1.6 재생

준비된 문의 Q-021·Q-022는 실시간 모드에서 고정 데이터를 기준으로 RAG 검색과 Claude 판단을 수행한다. 단계가 끝날 때마다 전송하고 방문자별 결과를 반영한다. 새 이슈 후보는 HOLD(NEW_ISSUE_CANDIDATE)로 보내 사람이 확인한다. 모드 꺼짐, 서비스 장애·시간 초과, 호출 예산·실행 한도 초과 시 저장된 과정으로 전환한다. 이미 전송한 단계가 있으면 저장된 재생 시작을 알리고 남은 단계와 최종 결과를 저장된 실행에서 보낸다. 실시간 시작은 `replay: false`, 라벨은 “실시간 처리”다. 한 스트림에서 저장된 재생으로 넘어가면 두 번째 `run.started`의 라벨로 갱신한다. 이미 반영한 실시간 결과는 `replay: true`, “저장된 실시간 처리 결과”로 다시 보여 준다. 공개 데모 기본값은 켜짐이며 방문자 하루 2회, 서버 하루 30회, 동시 1건, 실행당 90초다. 일별 횟수는 한국 시간 자정에 갱신하며, 외부 호출 전에 시도 횟수를 센다.

배포된 실시간 모드 설정은 `GET /meta` 응답 헤더 `X-Live-Play-Enabled`에서 확인한다. 전환 사유를 지원하는 버전은 같은 응답에 `X-Live-Play-Diagnostics: 1`을 보낸다. 실시간 실행이 저장된 재생으로 전환되면 SSE `run.started.label` 끝에 한도, 시간 초과, RAG 연결·인증 또는 실패한 처리 단계 등 확인된 사유를 붙인다. 예외 원문과 비밀값은 공개하지 않는다.

#### `POST /pending-posts/{postId}/play`
재생 대기 글 처리를 시작한다(FR-20). 본문 없음.
```json
{ "runId": "RUN-post-Q-021", "alreadyApplied": false }
```
`postId`가 재생 대기 글(`seed_role = PENDING`)이 아니거나 없는 글, 또는 백엔드가 지금 쓰는 고정 데이터 스냅샷에 판정이 없는 재생 대기 글(처리 전이라 타임라인 `pendingPosts`에 없는 글)이면 404 `NOT_FOUND`이고 `runId`를 돌려주지 않는다(기능명세서 3.5).

#### `GET /runs/{runId}/events?visitorId={uuid}` (SSE)
`Content-Type: text/event-stream`. 실시간 모드에서는 각 단계가 끝나는 즉시 보낸다. 저장된 재생의 단계 사이 간격은 저장된 값과 설정값 `replayGapMaxMs`(초기값 2000ms, 기능명세서 7) 중 작은 쪽.

| 이벤트 | `data` |
|---|---|
| `run.started` | `{ "runId": "…", "kind": "POST", "replay": true, "label": "저장된 실행 재생(고정 데이터 기준)", "steps": ["TYPE","CANDIDATES","GROUPING","ISSUE_UPDATE","IMPACT"] }` |
| `step.completed` | `{ "seq": 1, "step": "TYPE", "label": "유형 판단", "status": "DONE", "summary": "버그 증상 있음: … · 긴급 높음" }` |
| `run.completed` | `{ "runId": "…", "applied": true, "affectedIssueIds": ["ISS-001"], "post": Post }` |
| `run.failed` | `{ "runId": "…", "message": "재생이 끊겼습니다. 다시 눌러 주세요." }` |

- 서버는 이벤트를 보내거나 방문자 상태를 바꾸기 전에 대상을 검사한다. `kind = POST`인 실행은 연결된 글이 `seed_role = PENDING`이고 고정 데이터 스냅샷에 판정이 있을 때만, `kind = PREP_CARD`인 실행은 예정 업데이트의 준비 카드일 때만 보낸다. 초기 글의 실행이나 없는 `runId`면 SSE를 열지 않고 404 `NOT_FOUND`를 돌려준다(초기 글의 과정은 공개 재생 대상이 아니다, NFR-04·D-19).
- `step`과 `label`: `TYPE` 유형 판단 / `CANDIDATES` 후보 검색 / `GROUPING` 묶기 판단 / `ISSUE_UPDATE` 이슈 갱신 / `IMPACT` 영향 판단. 준비 카드: `READ_NOTE` 릴리스 노트 읽기 / `FIND_ISSUES` 지난 이슈 찾기 / `PICK_BASIS` 근거 고르기 / `BUILD_CARD` 카드 만들기. `CANDIDATES` 단계의 `summary` 예: "후보 이슈 3개 (비슷한 글에서: '타이틀 복귀 오류')". 각 단계에서 계산한 문구를 보낸다. 저장된 재생에서는 저장된 문구를 쓴다. 긴급도는 `TYPE` 단계의 `summary` 끝에 저장된 문구로 실린다. 별도 필드는 없다.
- `status`: `DONE` / `FAILED` / `SKIPPED`. `FAILED`인 단계의 `summary`는 "이 단계를 처리하지 못했습니다. 글은 보류함으로 보냈습니다."
- 저장된 단계가 `FAILED`여도 재생은 이어지고 `run.completed`(`post.result: "HOLD"`)로 끝난다. `run.failed`는 서버가 재생을 끝까지 보내지 못했을 때만 보낸다.
- 방문자 상태에 반영하는 시점은 `run.completed`를 보내기 직전이다. `applied: false`면 이미 반영된 재생이라 건수가 바뀌지 않았다는 뜻이다. 준비 카드 재생의 `run.completed`는 `{ "runId", "applied", "prepCardId" }`.
- 반영 직전에 서버는 연결 확인용 SSE 주석 `: ping`을 짧은 간격으로 두 번 보낸다. 보내지 못하거나 연결이 닫혔으면 반영하지 않는다. EventSource는 주석을 무시하므로 프론트가 처리할 것은 없다.
- `applied: false`는 두 경우에 온다. ① 그 방문자에게 이미 반영된 재생: 글 재생이면 `affectedIssueIds`와 `post`는 반영된 지금 상태 그대로 실린다. ② 스트림을 연 뒤 그 방문자가 되돌리기(`POST /visitor/reset`)를 한 경우: 아무것도 반영하지 않고, 글 재생이면 `affectedIssueIds`는 `[]`, `post`는 `null`이다. 준비 카드 재생은 두 경우 모두 `prepCardId`가 그대로 실린다.
- 프론트는 `run.completed`를 받으면 타임라인과 `affectedIssueIds`의 이슈를 다시 불러온다(이슈 순서, `holdCounts`, `ungroupedHighCounts`, `notGroupedCounts`, `played`가 바뀔 수 있다).
- 서버는 `run.completed` 또는 `run.failed`를 보낸 뒤 연결을 닫는다. 프론트는 자동으로 다시 연결하지 않는다.
- 종료 이벤트 없이 연결이 끊기면(EventSource `error`) 프론트는 `close()`로 스트림을 닫고 타임라인을 다시 불러온다. 그 글의 `played`(준비 카드 재생이면 그 업데이트의 `releaseNoteRegistered`)가 true면 반영된 것으로 보고 결과(이슈 목록 또는 `GET …/prep-card`)를 불러와 보여 준다. false면 "재생이 끊겼습니다. 다시 눌러 주세요."를 보여 준다. 다시 눌러도 중복 반영되지 않는다(`alreadyApplied`/`alreadyRegistered`).

### 1.7 해결 확인과 답변 (2순위)
예선 범위 밖(D-33). 결정할 답변 초안이 0건인 이슈는 해결 확인 뒤 `RESOLVED`에 머문다(승인 없이 "답변 완료"가 되지 않게, NFR-06).

#### `PUT /issues/{issueId}/resolution`
`{ "memo": "3.2.0에서 수정" }` (`memo`는 없어도 됨, 200자까지). 응답 200: `{ "issueStatus": "RESOLVED", "resolution": { "memo": "…", "resolvedAt": "…" }, "answerDraftCount": 11 }`.

#### `DELETE /issues/{issueId}/resolution`
해결 확인을 취소한다. 응답 200: `{ "issueStatus": "OPEN" }` 또는 `"TICKET_APPROVED"`. 취소 뒤 다시 계산한 직전 상태다. 아직 승인하지 않은 답변 초안은 `CANCELLED`가 되고, 이미 `APPROVED`인 초안과 기록은 남는다(기능명세서 3.7).

#### `GET /issues/{issueId}/answer-drafts?page=0&size=20`
해결 확인을 한 번도 하지 않았으면 빈 목록. 취소 뒤에는 초안이 `CANCELLED` 또는 `APPROVED`로 보인다. 항목은 `GET /drafts/{id}`와 같은 형식(`kind: "ANSWER"`). 고정 데이터의 (이슈, 글) 짝에만 초안이 있으므로, 방문자가 옮겨 오거나 재생으로 붙은 글은 항목에 없고 응답의 `noDraftPostIds`(글 ID 목록)로 따로 준다. 화면은 그 글에 "초안 없음(정정·재생으로 붙은 글)"을 보여 주고 답변 완료 판단에서 뺀다. 다른 이슈로 옮겨 간 글의 초안은 항목에 없다(기능명세서 3.7).

#### `POST /issues/{issueId}/answer-drafts/approve-all`
`PENDING`인 답변 초안 중 그 방문자의 현재 소속과 (이슈, 글)이 같은 초안만 고치지 않고 모두 승인한다. 옮겨 간 글의 초안은 승인하지 않는다(D-29). 요청: `{ "countsVersion": "…" }`(답변 초안 목록 항목에서 받은 값, 이슈 하나에 하나). 현재 값과 다르면 한 건도 승인하지 않고 409 `COUNTS_CHANGED`. 프론트는 목록을 다시 불러온다. 이슈가 `RESOLVED`·`ANSWERED`가 아니면 409 `NOT_RESOLVED`. 응답 200: `{ "approved": 9, "issueStatus": "ANSWERED" }`. 하나씩 승인할 때는 `POST /drafts/{draftId}/decision`을 쓴다.

### 1.8 요구사항 대응
| 요구사항 | 엔드포인트 |
|---|---|
| FR-01~04 | `GET /meta`, `GET /apps/{id}/timeline` |
| FR-06~11 | `POST …/release-note/register`, `GET …/prep-card`, `POST /prep-card-items/{id}/decision`, `POST /prep-cards/{id}/approve-all`, `GET /issues/{id}/snapshot` |
| FR-18~19 | `GET /apps/{id}/holds`, `GET /apps/{id}/issues`, `POST /posts/{id}/move` |
| FR-48 | `Post.urgency`, 이슈와 타임라인의 `urgency`, `ungroupedHighCounts`, `notGroupedCounts`, `GET /apps/{id}/ungrouped`, `GET /apps/{id}/not-grouped` |
| FR-20, NFR-11 | `POST /pending-posts/{id}/play`, `GET /runs/{id}/events` |
| FR-21~29 | `GET /issues/{id}`, `GET /issues/{id}/posts`, `GET /manual/clauses/{id}` |
| FR-30, FR-32~35 | `GET /drafts/{id}`, `POST /drafts/{id}/decision` |
| FR-37 | `X-Visitor-Id`, `POST /visitor/reset` |
| FR-38~41 | 1.7 |
| FR-42 | `Post.summary`, `Post.excerptKo`(2순위) |
| NFR-02 | `synthetic` 필드, `GET /meta`의 `banner` |
| NFR-04 | `Post.excerpt`, 리뷰가 실리는 목록은 `issues/{id}/posts`·`holds`·`ungrouped`·`not-grouped`·`answer-drafts`뿐이고 `size` 20까지, 전체 내려받기 없음 |

## 2부. Spring ↔ RAG 서버

- RAG 서버는 **검색만** 한다. 이슈, 소속, 건수, 승인을 저장하지 않는다(NFR-17).
- Spring은 이 API를 시드 처리 및 새 글 넣기의 실시간 모드에서 부른다(NFR-11).
- 기본 경로 `/rag/v1`. JSON, 필드는 `snake_case`(Python 쪽 관례). Spring의 어댑터가 `camelCase`로 바꾼다.
- 인증: 헤더 `X-Internal-Token`. 값은 두 서버의 환경 변수 `RAG_INTERNAL_TOKEN`. 틀리면 401.
- 시간 제한과 재시도는 Spring 설정값 `ragTimeoutSec`·`retryCount`를 따른다(초기값 10초, 1회, 기능명세서 7).

### 2.1 색인 입력
RAG 서버는 색인을 스스로 만든다. 입력 파일은 기능명세서 6.1과 같다.

| 색인 | 입력 | 단위 | ID |
|---|---|---|---|
| 글 | `data/private/reviews.csv`(실제 리뷰), `data/seed/inquiries.jsonl`(가상 문의) | 글 한 건 | Spring과 같은 글 ID(`R-00001`, `Q-001`) |
| 매뉴얼 | `data/seed/manual/*.md` | 조항 하나(`## M-01 …` 머리말부터 다음 머리말 전까지) | `파일#조항`(예: `bug-report#M-01`) |

- Spring은 적재 뒤 색인 대상 글 목록 `data/private/post-ids.csv`(`post_id, channel, source_ref, package_id, lang`)를 내보낸다. 데모 기간의 REVIEW 전부와 INQUIRY에서 재생 대기 글(`seed_role = PENDING`)을 뺀 목록이다. RAG는 이 목록에 있는 글만 색인한다. 본문은 REVIEW면 `source_ref`로 `reviews.csv`에서, INQUIRY면 `post_id`로 `inquiries.jsonl`에서 찾는다. 목록에 없는 원본 행은 색인하지 않는다. 이 파일은 저장소에 올리지 않는다.
- 재생 대기 글(`seed_role = PENDING`)은 글 색인에 **넣지 않는다.** 자기 자신이 후보로 나오지 않게 하기 위해서다(`post-ids.csv`에 없으므로 자동으로 빠진다).
- 색인에는 글의 패키지 ID를 함께 둔다. 검색을 앱으로 거를 때 쓴다.
- 임베딩 모델은 한국어 글로 일본어 글을, 일본어 글로 한국어 글을 찾을 수 있는 다국어 모델이어야 한다. 모델 선택은 RAG 담당이 한다.
- 시드 처리는 배포 서버의 seed 훅이 `process` → 백엔드 재시작 → `verify` 순서로 돌린다(D-34, `deploy/README.md`). 배포 RAG는 rag 훅이 같은 `post-ids.csv`와 원문으로 색인하고 `/health` 건수(2.4)로 확인한다. 비공개 파일(`data/private/reviews.csv`, `post-ids.csv`)은 저장소 밖 경로로 RAG 담당에게 넘긴다.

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
- `text` 1~4000자. `top_k` 1~50. `exclude_post_ids`는 없어도 된다. Spring은 초기 글을 검색할 때 `exclude_post_ids`에 그 글의 ID를 넣는다.
- `package_id`로 거른 결과만 준다. 언어로는 거르지 않는다.

응답 200:
```json
{ "results": [ { "post_id": "R-00412", "score": 0.83 } ] }
```
- `score`는 0~1, 큰 순서. 점수 하한 없이 `package_id`에 맞는 글 중 상위 `top_k`건을 준다(제외 글 뺀 뒤). 맞는 글이 `top_k`보다 적으면 있는 만큼, 하나도 없으면 빈 배열(오류 아님).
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
{ "status": "ok", "post_count": …, "clause_count": 10, "embedding_model": "…", "index_built_at": "2026-12-10T02:00:00Z", "fingerprint": "…" }
```
Spring은 시드 처리를 시작하기 전에 이 값을 부른다. Spring은 `post_count`를 DB에서 `seed_role <> PENDING`인 글 수(= `post-ids.csv` 행 수)와 비교한다. `post_count`가 그 수와 같고 `clause_count`가 `manual_clause` 수와 같은지 확인한다. 다르면 시드 처리를 시작하지 않는다. `fingerprint`는 색인한 글·조항 ID 목록의 해시이고, 옛 색인 파일에는 없어 null일 수 있다.

### 2.5 오류
| HTTP | 본문 | 언제 |
|---|---|---|
| 400 | `{ "detail": "…" }` | 필수 값 없음, 범위 밖 |
| 401 | `{ "detail": "unauthorized" }` | 토큰 틀림 |
| 503 | `{ "detail": "index not ready" }` | 색인이 아직 없음 |
| 503 | `{ "detail": "embedding failed" }` | 질의 임베딩을 만들지 못함(임베딩 API 실패) |
| 500 | `{ "detail": "internal error" }` | 처리되지 않은 오류 |

Spring은 재시도 뒤에도 실패하면, 글 처리(기능명세서 3.1) 중이면 그 글을 `HOLD(PROCESS_FAILED)`로 둔다. 이슈별 매뉴얼 검색(3.3)이나 준비 카드 검색(3.6) 중이면 시드 처리를 멈추고 로그를 남긴다. 실패를 빈 검색 결과나 "근거 없음"으로 저장하지 않는다.

### 2.6 RAG 점검 테스트 (FR-15 ③, FR-27 ④)
임베딩 키가 있을 때만 도는 태그 테스트로 `rag/`에 둔다. 시드 처리 전에 한 번 돌리고 결과를 PR에 적는다.

| 사례 | 질의 | 기대 |
|---|---|---|
| 한→일 | 한국어 가상 문의 "GLL 들어가면 튕겨요" | 상위 8건 안에 "타이틀 복귀 오류"의 일본어 리뷰가 1건 이상 |
| 일→한 | "타이틀 복귀 오류"의 일본어 리뷰 1건 | 상위 8건 안에 같은 이슈의 한국어 가상 문의가 1건 이상 |
| 매뉴얼 | "버그 제보에 필요한 정보" | 상위 6건 안에 기대 조항 ID가 모두 들어 있다. 기대 조항 ID는 매뉴얼(`data/seed/manual/bug-report.md`)의 `[REQUIRED_INFO]` 조항 ID(예: `bug-report#M-01`)이고, 테스트 코드에 목록으로 고정한다 |

기대 글 ID는 시드 확정표(`docs/planning/seed-plan.csv`)에서 `expected`가 '타이틀 복귀 오류'인 글을 `post-ids.csv`의 ID로 바꾼 것이다. REVIEW는 `seed-plan.post_ref = post-ids.source_ref`로 맞춰 `post_id`(`R-…`)를 쓰고, INQUIRY는 `post_ref`(`Q-nnn`)를 그대로 쓴다. `post-ids.csv`에 없는 글(재생 대기 글)은 기대 집합에 넣지 않는다. 재생 대기 글은 질의로만 쓸 수 있다. 기대 조항 ID에 없는 다른 조항만 나오면 실패다. 조항 번호가 바뀌면 목록도 함께 고친다.

## 3. 스스로 정한 것

- 방문자 구분은 `X-Visitor-Id` 헤더로 한다. 쿠키를 쓰지 않는 것은 프론트와 백엔드의 도메인이 다를 때 설정이 줄기 때문이다.
- 과정 전달은 SSE다. 재생은 `POST …/play`로 `runId`를 받고 `GET /runs/{id}/events`로 듣는 두 단계다.
- 집계가 바뀐 승인 요청은 409로 거부하고 프론트가 다시 불러온다.
- 준비 카드의 근거 이슈는 `GET /issues/{id}/snapshot?at=basis`와 `GET /issues/{id}/posts?at=basis`로 고정 데이터 기준 값을 따로 본다.
- Spring과 RAG가 같은 글 ID를 쓰도록 Spring이 색인 대상 글 목록(`post-ids.csv`)을 내보내고, RAG는 이 목록에 있는 글만 색인한다.
- Spring ↔ RAG 사이에 내부 토큰을 둔다. RAG 서버가 공개 URL로 배포되기 때문이다.
- 공개 재생은 재생 대기 글과 예정 업데이트의 준비 카드만 대상으로 하고, 그 밖의 `postId`·`runId`는 404로 막는다.
- 종료 이벤트 없이 끊긴 재생은 타임라인의 `played`·`releaseNoteRegistered`로 반영 여부를 판단한다.
- `ANSWER` 초안의 조회·결정·일괄 승인은 방문자의 현재 소속과 (이슈, 글)이 같은 초안만 허용한다.
- 긴급도는 글에는 저장된 값을, 이슈에는 Spring이 센 최댓값을 내려 준다. 값이 목록 밖이거나 비면 글을 보류하지 않고 null("긴급도 없음")로 내려 준다. 긴급도 순위는 `HIGH` > `NORMAL` > `LOW` > null이고 정렬은 Spring이 정해 내려 주며 프론트는 다시 정렬하지 않는다.
- 묶이지 않은 글은 `GET /apps/{id}/ungrouped`(긴급 높음인 글만)와 `GET /apps/{id}/not-grouped`(긴급도와 상관없이 전부)로 따로 본다. 두 목록 모두 긴급도 쿼리는 없고, 한 번에 20건·리뷰 본문 앞 200자 제한을 그대로 지킨다. 전체 목록은 12-13에 건희 요청으로 실제 리뷰 공개 범위를 넓혀 더했다(D-36).
- 글 목록의 `size`가 20을 넘으면 오류 대신 20으로 줄여 응답한다.
- 시드 처리는 배포 서버의 seed 훅이 `process` → 백엔드 재시작 → `verify`로 돌리고, 배포 RAG는 rag 훅이 같은 입력으로 색인한다(D-34, `deploy/README.md`. 12-13에 "로컬 DB·로컬 RAG로 처리"에서 바뀜).
