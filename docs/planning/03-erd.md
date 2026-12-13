# 업데이트 운영 에이전트 — ERD (데이터 모델)

- 작성일: 2026-12-10
- 기준: [요구사항 명세서](01-requirements.md), [기능명세서](02-functional-spec.md). 상태 값과 이름은 기능명세서 2장과 같다.
- 이 데이터는 모두 Spring(backend)이 가진다. RAG 서버는 검색용 색인만 따로 가지며 이 표들을 읽거나 쓰지 않는다(NFR-17).
- 저장소: PostgreSQL 하나. 표 이름과 열 이름은 `snake_case`, 열과 이름이 같은 API 필드는 `camelCase`로 바꾼 것이다. 이름이나 모양이 다른 필드(예: `narrative` → `editable`, `body` → `excerpt`, `*_snapshot` → `approval`의 필드)는 [API 명세서](04-api.md)가 기준이다.

## 1. 원칙

1. **고정 데이터와 방문자 상태를 표로 나눈다.** 고정 데이터 표는 시드 처리만 쓰고, 공개 화면의 요청은 방문자 상태 표만 쓴다(FR-37). 방문자 상태 표는 이름이 `visitor_`로 시작하거나 `visitor_id` 열을 가진다. `issue`만 두 성격을 함께 가진다. 공개 화면의 요청은 `origin = VISITOR`이고 `visitor_id`가 자기 것인 행만 넣거나 지우고, `FIXED`·`PENDING_REPLAY` 행은 건드리지 않는다. 예외: `live_play_daily_usage`는 실시간 처리 한도용 표로, 방문자 ID를 `scope_id`에 담고 되돌리기에서 지우지 않는다.
2. **세어서 나오는 값은 저장하지 않는다.** 전후 건수, 판정, 기준 업데이트, 영향 버전, 빠진 정보 n·m, 업데이트 상태, 이슈 상태, 카드 상태, 이슈 긴급도, 보류·묶이지 않은 글 건수는 요청 때 코드가 계산한다(기능명세서 4.1). 예외는 둘이다: 준비 카드 항목의 근거 건수(근거 기준 시각의 값을 복사), 승인 기록의 건수(승인 당시 값을 복사).
3. **실제 리뷰와 계정 기록 사이에 관계가 없다.** 계정·제재·거래 표 자체를 두지 않는다(NFR-03). 3순위에서 계정 표를 추가하더라도 `post`에서 가는 외래 키는 INQUIRY에만 허용한다.
4. **가상 데이터에는 `synthetic` 열이 있다.** `app_update`, `change_item`, `release_note`, `post`, `manual_clause`. REVIEW 글과 추정한 버전 행만 `false`다.
5. 리뷰 원문(`post.body`)과 구글 플레이 리뷰 ID(`post.source_ref`)는 DB에만 있고, API는 본문 앞 200자만 내보낸다(NFR-04).

## 2. 전체 그림

```mermaid
erDiagram
    app ||--o{ app_market : "마켓별 수집 범위"
    app ||--o{ app_update : "타임라인"
    app_update ||--o{ change_item : "변경 항목"
    app_update ||--o{ release_note : "릴리스 노트 판"
    release_note ||--o{ change_item : "판에 속한 항목"
    app ||--o{ post : "글"
    app ||--o{ issue : "이슈"

    post ||--o| post_judgment : "처리 결과"
    post ||--o| post_summary : "글 요약"
    post ||--o| issue_membership : "초기 소속"
    issue ||--o{ issue_membership : ""
    issue ||--o{ post_judgment : "붙은(붙을) 이슈"
    post ||--o{ post_info_check : "필수 정보 확인"
    manual_clause ||--o{ post_info_check : ""

    issue ||--o| issue_impact : "영향 해석과 매뉴얼 검색 결과"
    change_item ||--o{ issue_impact : "관련 가능성"
    issue ||--o{ issue_action : "다음 할 일"
    manual_clause ||--o{ issue_action : "근거 조항"
    issue ||--o{ draft : "초안"
    post ||--o{ draft : "답변 대상"

    release_note ||--o| prep_card : "준비 카드"
    prep_card ||--o{ prep_card_item : "항목"
    change_item ||--o{ prep_card_item : ""
    issue ||--o{ prep_card_item : "근거 이슈"

    run ||--o{ run_step : "단계"
    post ||--o| run : "글 처리 과정"
    prep_card ||--o| run : "카드 생성 과정"

    visitor ||--o{ visitor_replay : "재생 반영"
    visitor ||--o{ visitor_post_move : "옮긴 기록"
    visitor ||--o{ visitor_release_note : "등록"
    visitor ||--o{ approval_record : "승인 기록"
    visitor ||--o{ visitor_resolution : "해결 확인"
    visitor ||--o{ issue : "방문자가 만든 이슈"
    post ||--o{ visitor_replay : ""
    post ||--o{ visitor_post_move : ""
    issue ||--o{ visitor_post_move : "옮긴 곳"
    app_update ||--o{ visitor_release_note : ""
    release_note ||--o{ visitor_release_note : "등록한 판"
    draft ||--o{ approval_record : ""
    prep_card_item ||--o{ approval_record : ""
    issue ||--o{ visitor_resolution : ""
```

## 3. 고정 데이터

고정 데이터 표는 배포 서버의 seed 훅이 배포 DB에서 직접 만든다. 순서는 `process`(못 한 글만 이어서 처리) → 백엔드 재시작(고정 데이터를 다시 읽게) → `verify`다(D-34, `deploy/README.md`). 로컬에서 처리해 덤프·복원하는 방식은 쓰지 않는다(12-13 바뀜).

### 3.1 앱과 업데이트

**`app`**
| 열 | 형 | 설명 |
|---|---|---|
| `package_id` | text PK | 예: `jp.cocone.livly` |
| `name_ko`, `name_ja` | text | 표시 이름(텍스트만) |
| `processed` | boolean | Claude로 처리하는 앱인가. 1순위는 리블리만 `true` |

**`app_market`** — 마켓별 수집 범위 (요구사항 2장)
| 열 | 형 | 설명 |
|---|---|---|
| `package_id` | text FK → app | PK의 일부 |
| `market` | text | `KR` / `JP`. PK의 일부 |
| `collected_count` | int | 수집한 리뷰 수 |
| `cap_reached` | boolean | 500건 상한에 닿았나 |
| `first_review_on` | date | 가장 이른 리뷰 날짜 |
| `range_start`, `range_end` | date | 수집 범위. 적재할 때 코드가 계산 |

**`app_update`**
| 열 | 형 | 설명 |
|---|---|---|
| `id` | text PK | 예: `UPD-livly-3.1.0` |
| `package_id` | text FK → app | |
| `kind` | text | `VERSION` / `EVENT`(버전 없는 가챠·이벤트, 2순위) |
| `label` | text | 버전 문자열 또는 항목 이름 |
| `base_date` | date null | 기준일 `D`. "출시일 알 수 없음"이면 null |
| `base_date_estimated` | boolean | 리뷰에서 추정한 날짜인가 |
| `first_seen_on` | date null | 그 버전이 처음 나타난 리뷰 날짜(추정의 근거) |
| `planned` | boolean | 예정 업데이트인가(가상 버전) |
| `synthetic` | boolean | 예정 업데이트와 `EVENT`는 `true`. 리뷰에서 추정한 버전 행은 `false` |

- 유일: (`package_id`, `label`).

**`change_item`** — 변경 항목 (항상 가상)
| 열 | 형 | 설명 |
|---|---|---|
| `id` | text PK | 예: `CHG-livly-3.1.0-01` |
| `update_id` | text FK → app_update | |
| `release_note_id` | text FK → release_note null | 예정 업데이트의 릴리스 노트에 속한 항목이면 그 판 |
| `kind` | text | `GACHA` / `EVENT` / `FEATURE` / `BUGFIX` |
| `title`, `description` | text | |
| `synthetic` | boolean | 항상 `true` |

**`release_note`** — 예정 업데이트의 릴리스 노트 판 (FR-07, FR-46)
| 열 | 형 | 설명 |
|---|---|---|
| `id` | text PK | |
| `update_id` | text FK → app_update | |
| `revision` | int | 1부터. 1순위는 1만 있음 |
| `content_hash` | text | 항목 내용의 해시. 같은 내용 재등록을 가려낸다 |
| `superseded` | boolean | 새 판으로 대체됐나(3순위) |
| `synthetic` | boolean | 항상 `true` |

- 유일: (`update_id`, `revision`), (`update_id`, `content_hash`).

### 3.2 글과 이슈

**`post`**
| 열 | 형 | 설명 |
|---|---|---|
| `id` | text PK | REVIEW `R-00001`, INQUIRY `Q-001` |
| `channel` | text | `REVIEW` / `INQUIRY` / `CUSTOM`(3순위) |
| `package_id` | text FK → app | |
| `market` | text null | REVIEW만. `KR` / `JP` |
| `lang` | text | `ko` / `ja` |
| `posted_on` | date | CSV의 날짜 그대로(C-2) |
| `rating` | int null | REVIEW만 |
| `app_version` | text null | 비어 있으면 버전 미상 |
| `body` | text | 원문. API는 앞 200자만 |
| `source_ref` | text null | 구글 플레이 리뷰 ID. API로 내보내지 않음. 유일 |
| `seed_role` | text | `INITIAL` / `PENDING`(재생 대기) / `NONE`(처리하지 않는 리뷰). `PENDING`은 INQUIRY만이고, 적재 때 `PENDING`인 REVIEW가 있으면 적재를 멈춘다. 적재가 끝난 DB에는 추가 적재(`load-pending`, 기능명세서 3.5)로 `PENDING` 행만 더할 수 있고, 기존 행은 바뀌지 않는다 |
| `seed_order` | int null | 초기 글의 처리 순서 |
| `answerable` | boolean | 답변할 수 있나. REVIEW는 `true`, INQUIRY는 시드 값 |
| `synthetic` | boolean | REVIEW `false`, INQUIRY `true` |
| `excerpt_ko` | text null | 2순위. `lang = ja`인 글의 공개 발췌(앞 200자)의 한국어 기계 번역(FR-42). 시드 처리에서 만든다 |

- 검사: `channel = 'REVIEW'`이면 `market`이 있고 `synthetic = false`. `channel = 'INQUIRY'`이면 `market`이 null이고 `synthetic = true`.
- 색인: (`package_id`, `channel`, `market`, `posted_on`) — 분모를 셀 때 쓴다.

**`post_judgment`** — 글 한 건의 처리 결과 (기능명세서 3.1). 처리한 글마다 한 행
| 열 | 형 | 설명 |
|---|---|---|
| `post_id` | text PK, FK → post | |
| `type_label` | text null | `BUG` / `ACCOUNT` / `REPORT` / `OTHER`만 저장(검사). 1단계 응답을 받은 글은 결과가 무엇이든(1단계 `INVALID_OUTPUT`, 3단계 HOLD 포함) 목록 안의 값만 저장하고 목록 밖 값은 null. `HOLD(PROCESS_FAILED)` 글은 null(1단계가 성공한 뒤 뒤 단계에서 실패해도 null) |
| `bug_symptom` | text null | `HAS` / `NONE` / `UNKNOWN`만 저장(검사). null 규칙은 `type_label`과 같다 |
| `symptom_ko` | text null | 증상 한 문장. `bug_symptom = HAS`이고 1단계 응답에 값이 있을 때만. `HOLD(PROCESS_FAILED)` 글은 null |
| `urgency` | text null | `HIGH` / `NORMAL` / `LOW`만 저장(검사). 1단계에서 받은 글의 긴급도(FR-48). 목록 밖이거나 빈 값은 null로 저장하고 글은 보류하지 않는다(나머지 처리는 그대로). `HOLD(PROCESS_FAILED)` 글은 null. 2~5단계와 영향 해석·매뉴얼 대조·초안·준비 카드·답변 초안의 Claude 입력에 넣지 않는다 |
| `urgency_reason` | text null | 긴급도 이유. 글의 언어와 관계없이 한국어 한 문장. 비어도 된다. `HOLD(PROCESS_FAILED)` 글은 null |
| `stage` | text null | 발생 단계 |
| `result` | text | `ATTACHED` / `NEW_ISSUE` / `HOLD` / `NOT_GROUPED` |
| `hold_reason` | text null | `SYMPTOM_UNKNOWN` / `STAGE_UNKNOWN` / `APP_UNKNOWN` / `INVALID_OUTPUT` / `PROCESS_FAILED` |
| `issue_id` | text FK → issue null | 붙은(붙을) 이슈. 재생 대기 글은 재생했을 때 붙을 이슈 |
| `reason` | text null | 묶기 이유 한두 문장. `result`가 `ATTACHED`·`NEW_ISSUE`인 시드 처리 결과는 비어 있지 않다(빈 이유는 `HOLD(INVALID_OUTPUT)`, 기능명세서 3.1). 3단계까지 가지 않은 글(`NOT_GROUPED`, 1단계 HOLD, `PROCESS_FAILED`)은 null |
| `issue_summary_after` | text null | 재생 대기 글만: 재생 뒤의 이슈 요약 |

- `post_judgment`가 없는 REVIEW는 `UNPROCESSED`다.
- 검사(시드 처리 ⑤ 끝, 기능명세서 3.5): `seed_role = PENDING`이고 `result = ATTACHED`인 글은 `issue_id`마다 한 건까지다.

**`post_summary`** — 글 요약 (FR-42, 기능명세서 1장 시드 처리 ⑦). 처리한 글(`post_judgment`가 있는 글, 재생 대기 글 포함)마다 많아야 한 행
| 열 | 형 | 설명 |
|---|---|---|
| `post_id` | text PK, FK → post (on delete cascade) | |
| `ko` | text | 한국어 요약. 글쓴이가 무엇을 말하는지 한두 문장(1~400자) |
| `ja` | text | 일본어 요약. 같은 내용 |
| `en` | text | 영어 요약. 같은 내용 |
| `created_at` | timestamptz | 만든 시각 |

- 요약 생성이 실패했거나 응답이 검증을 통과하지 못한 글에는 행이 없다. 행이 없어도 시드 처리와 검증은 실패하지 않는다.
- 글 본문에만 달려 있는 값이라 재처리(고정 데이터 지우기) 때 지우지 않는다. 글을 다시 적재하면(`post` 삭제) 함께 지워진다.
- 고정 데이터 표와 함께 배포 서버의 seed 훅 처리로 배포 DB에 만들어진다(D-34).

**`issue`**
| 열 | 형 | 설명 |
|---|---|---|
| `id` | text PK | 고정 `ISS-001`, 방문자가 만든 것 `ISS-V-…` |
| `package_id` | text FK → app | |
| `title` | text | |
| `summary` | text null | 방문자가 만든 이슈는 null |
| `origin` | text | `FIXED` / `PENDING_REPLAY`(재생 대기 글이 만들 이슈) / `VISITOR` |
| `visitor_id` | text FK → visitor null | `VISITOR`일 때만 |
| `created_at` | timestamptz | 준비 카드 근거의 자격(FR-08)에 쓴다 |

- 검사: `origin = VISITOR`이면 `visitor_id`가 있고, 그 밖이면 null이다.
- `PENDING_REPLAY` 이슈는 그 글을 재생한 방문자에게만, `VISITOR` 이슈는 만든 방문자에게만 보인다. 이슈를 가리키는 모든 방문자 요청(이슈와 초안의 조회·결정, 이동의 대상 이슈, 해결 확인)은 이 가시성으로 먼저 검사하고, 보이지 않으면 404다.

**`issue_membership`** — 고정 데이터의 초기 소속. 초기 글 중 이슈에 묶인 글마다 한 행
| 열 | 형 | 설명 |
|---|---|---|
| `post_id` | text PK, FK → post | 한 글은 한 이슈에만(FR-17) |
| `issue_id` | text FK → issue | |

- 검사(시드 처리 ③ 끝): 행마다 `post_judgment.result`가 `ATTACHED` 또는 `NEW_ISSUE`이고 `issue_id`가 같다. `HOLD`, `NOT_GROUPED`, `PENDING` 글에는 행이 없다(FR-17).

**`issue_impact`** — 영향 해석과 매뉴얼 검색 결과 (기능명세서 3.2, 3.3)
| 열 | 형 | 설명 |
|---|---|---|
| `issue_id` | text PK, FK → issue | |
| `related_change_item_id` | text FK → change_item null | 관련 가능성 항목 |
| `reason` | text null | 해석을 돌리지 않는 이슈는 null |
| `evidence_insufficient` | boolean null | 해석을 돌리지 않는 이슈는 null |
| `clause_ids` | text[] | 기능명세서 3.3 1단계에서 받아 Spring이 걸러 낸 조항 ID(검색 순서). 티켓의 근거 조항과 다음 할 일 입력은 이 값에서 만든다 |

**`manual_clause`** — 매뉴얼 조항. Spring이 `data/seed/manual/*.md`에서 읽어 넣는다 (PR #17에서 넘긴 지적)
| 열 | 형 | 설명 |
|---|---|---|
| `id` | text PK | `bug-report#M-01` (`파일#조항`) |
| `number` | text | `M-01` |
| `kind` | text | `REQUIRED_INFO` / `ORDER` / `CONDITION` / `HANDOFF` / `PRE_UPDATE` / `ANSWER_GUIDE` |
| `title`, `body` | text | 조항 원문. 조항 번호를 누르면 이 값을 보여 준다 |
| `info_key` | text null | `REQUIRED_INFO`만. `DEVICE` / `OS_VERSION` / `APP_VERSION` / `REPRO_STEPS` |
| `target_channels` | text[] | 이 조항이 요구되는 채널. 대상 여부를 코드가 정할 때 쓴다 |
| `synthetic` | boolean | 항상 `true` |

**`post_info_check`** — 글과 필수 정보의 짝 (FR-28)
| 열 | 형 | 설명 |
|---|---|---|
| `post_id` | text FK → post | PK의 일부 |
| `info_key` | text | PK의 일부 |
| `clause_id` | text FK → manual_clause | 근거 조항 |
| `status` | text | `CONFIRMED` / `MISSING`. "대상 아님"은 행을 만들지 않고 `target_channels`로 가린다 |

- 글에 붙어 있으므로 글을 옮겨도 따라간다. n·m은 방문자에게 보이는 소속으로 다시 센다.
- 대상 글인데 행이 없으면 미확인으로 센다. 예외: `info_key=APP_VERSION`이고 REVIEW이며 `post.app_version`이 있으면, 행이 없어도 확인됨으로 센다(기능명세서 3.3 4번).
- 재생 대기 글의 행도 시드 처리 ⑤에서 만든다.

**`issue_action`** — 다음 할 일과 추가 확인 질문 (FR-29)
| 열 | 형 | 설명 |
|---|---|---|
| `id` | bigserial PK | |
| `issue_id` | text FK → issue | |
| `kind` | text | `QUESTION` / `NEXT_STEP` |
| `text` | text | |
| `clause_id` | text FK → manual_clause | 근거 조항(필수) |
| `seq` | int | 표시 순서 |
| `owner` | text null | 담당 부서. 근거에 없으면 null |
| `due` | text null | 기한. 근거에 없으면 null |
| `done` | boolean null | 완료 여부. 근거에 없으면 null |

### 3.3 초안

**`draft`** — 초안 원본. 방문자가 고친 내용은 승인 기록에 남고 이 표는 바뀌지 않는다
| 열 | 형 | 설명 |
|---|---|---|
| `id` | text PK | 예: `DRF-ISS-001-TICKET` |
| `kind` | text | `TICKET` / `QUESTION` / `ANSWER` / `KNOWN_ISSUE` |
| `issue_id` | text FK → issue | |
| `post_id` | text FK → post null | `ANSWER`만: 답변 대상 글 |
| `lang` | text null | `ANSWER`만: 본문 언어. 그 밖은 null |
| `narrative` | jsonb | 고칠 수 있는 서술 칸. 종류별 키는 아래 |

- 유일: (`issue_id`, `kind`, `post_id`)를 `NULLS NOT DISTINCT`로 둔다(PostgreSQL 15 이상). 쓸 수 없으면 `post_id IS NULL`인 행에 (`issue_id`, `kind`) 부분 유일 색인을 둔다.
- 검사: `kind = ANSWER`이면 `post_id`가 있고, 그 밖은 `post_id`가 null이다.
- `narrative`의 키:
  - `TICKET`: `title`, `symptom`, `reproHints`, `severity`, `severityReason`
  - `QUESTION`: `body`
  - `ANSWER`: `body`, `bodyKo`(일본어일 때)
  - `KNOWN_ISSUE`: `bodyKo`, `bodyJa`
- Spring이 채우는 칸(영향 버전, 전후 건수, 대표 글, 관련 가능성 항목, 근거 조항, 빠진 정보 요약)은 저장하지 않고 조회할 때 만든다.

### 3.4 준비 카드

**`prep_card`** — (업데이트, 릴리스 노트 판)마다 하나 (FR-07)
| 열 | 형 | 설명 |
|---|---|---|
| `id` | text PK | |
| `release_note_id` | text FK → release_note, 유일 | |
| `basis_at` | timestamptz | 근거 기준 시각 |

**`prep_card_item`**
| 열 | 형 | 설명 |
|---|---|---|
| `id` | text PK | |
| `card_id` | text FK → prep_card | |
| `change_item_id` | text FK → change_item | |
| `seq` | int | 표시 순서 |
| `basis_type` | text | `PAST_ISSUE` / `MANUAL` / `NONE` |
| `basis_issue_id` | text FK → issue null | `PAST_ISSUE`일 때 |
| `basis_clause_ids` | text[] | 근거 조항 |
| `basis_reason` | text null | 채택된 근거의 이유(`PAST_ISSUE`면 이슈 이유, `MANUAL`이면 조항 이유) |
| `basis_counts` | jsonb null | `PAST_ISSUE`일 때: 근거 기준 시각의 기준 업데이트 ID와 마켓별 전후 건수·판정, 채널별 건수(복사본) |
| `narrative` | jsonb | 고칠 수 있는 칸: `expectedInquiries`(목록), `preCheckRequest`, `answerTemplateKo`, `answerTemplateJa`, `answerTemplateJaKo`, `watchItem` |

- 유일: (`card_id`, `change_item_id`).

### 3.5 재생본

**`run`** — 저장된 실행 (NFR-11)
| 열 | 형 | 설명 |
|---|---|---|
| `id` | text PK | |
| `kind` | text | `POST` 글 처리 / `PREP_CARD` 준비 카드 생성 |
| `post_id` | text FK → post null | `POST`일 때 |
| `prep_card_id` | text FK → prep_card null | `PREP_CARD`일 때 |
| `model` | text | 실행에 쓴 모델 이름 |
| `executed_at` | timestamptz | 실제 실행 시각 |
| `input_tokens`, `output_tokens` | int | 비용 집계용(NFR-08) |

- 검사: `kind = POST`이면 `post_id`만, `kind = PREP_CARD`이면 `prep_card_id`만 있다. `post_id`와 `prep_card_id`는 각각 유일하다. 카드와 글의 실행은 `run`에서 찾는다.

**`run_step`**
| 열 | 형 | 설명 |
|---|---|---|
| `run_id` | text FK → run | PK의 일부 |
| `seq` | int | PK의 일부. 1부터 |
| `step` | text | 글 처리: `TYPE` / `CANDIDATES` / `GROUPING` / `ISSUE_UPDATE` / `IMPACT`. 준비 카드: `READ_NOTE` / `FIND_ISSUES` / `PICK_BASIS` / `BUILD_CARD` |
| `status` | text | `DONE` / `FAILED` / `SKIPPED` |
| `summary` | text | 화면에 보일 결과 한 줄 |
| `gap_ms` | int | 앞 단계가 끝난 뒤 이 단계가 끝날 때까지 걸린 시간 |

- 글 처리 과정은 초기 글도 저장한다. 공개 화면에서 재생하는 것은 재생 대기 글(`post.seed_role = 'PENDING'`)과 준비 카드의 과정뿐이고, 초기 글의 `run`은 API로 내보내지 않는다(04-api.md 1.6에서 404). `visitor_replay`에는 재생 대기 글만 들어간다.
- `step = CANDIDATES`의 `summary`에는 후보 수와 비슷한 글에서 나온 후보 이슈 이름(최대 3개)이 들어간다(기능명세서 3.1). 후보 목록 자체는 따로 저장하지 않는다.

## 4. 방문자 상태

**`visitor`**
| 열 | 형 | 설명 |
|---|---|---|
| `id` | text PK | 브라우저가 만든 UUID |
| `first_seen_at`, `last_seen_at` | timestamptz | 30일 동안 접속이 없으면 그 방문자의 상태를 지운다 |
| `reset_count` | integer not null default 0 | 되돌리기(FR-37) 횟수. 재생 스트림은 열 때 읽은 값과 반영 직전 값이 다르면 반영하지 않는다(04-api.md 1.6) |

**`visitor_replay`** — 재생 결과를 반영한 기록 (FR-20)
| 열 | 형 | 설명 |
|---|---|---|
| `visitor_id` | text FK → visitor | PK의 일부 |
| `post_id` | text FK → post | PK의 일부. `seed_role = 'PENDING'`인 글만 |
| `applied_at` | timestamptz | |
| `live_result` | text, nullable | 실시간 판정 및 다섯 단계 JSON. 값이 있으면 이 방문자의 글 상태와 건수에 우선 적용한다. |

- PK가 (방문자, 글)이라 두 번 반영되지 않는다.

**`live_play_daily_usage`** — 한국 날짜와 범위(방문자 ID 또는 전체)를 키로 실시간 처리 시도 횟수를 센다. 되돌리기 뒤에도 유지한다.
| 열 | 형 | 설명 |
|---|---|---|
| `usage_day` | date | 한국 날짜. PK의 일부 |
| `scope_id` | text | 방문자 ID 또는 전체 범위 키. PK의 일부 |
| `attempts` | int (> 0) | 그날 시도 횟수 |

**`visitor_post_move`** — 옮긴 기록 (FR-18, FR-19)
| 열 | 형 | 설명 |
|---|---|---|
| `id` | bigserial PK | |
| `visitor_id` | text FK → visitor | |
| `post_id` | text FK → post | |
| `from_issue_id` | text FK → issue null | null이면 보류함에서 옴 |
| `to_issue_id` | text FK → issue null | null이면 `to_state`가 `OTHER` |
| `to_state` | text | `ISSUE` / `OTHER`("그 외로 닫기") |
| `moved_at` | timestamptz | |

- 같은 글은 (`moved_at`, `id`)가 가장 큰 행이 현재 소속이다. 기록은 지우지 않는다.

**`visitor_release_note`** — 릴리스 노트 등록 (FR-06, FR-07)
| 열 | 형 | 설명 |
|---|---|---|
| `visitor_id` | text FK → visitor | PK의 일부 |
| `update_id` | text FK → app_update | PK의 일부 |
| `release_note_id` | text FK → release_note | 등록한 판 |
| `registered_at` | timestamptz | |

**`approval_record`** — 승인·반려 기록 (FR-33, FR-34)
| 열 | 형 | 설명 |
|---|---|---|
| `id` | bigserial PK | |
| `visitor_id` | text FK → visitor | |
| `target_type` | text | `DRAFT` / `PREP_ITEM` |
| `draft_id` | text FK → draft null | |
| `prep_card_item_id` | text FK → prep_card_item null | |
| `action` | text | `APPROVE` / `REJECT` |
| `edited` | boolean | 서술 칸을 고쳤나("수정 후 승인") |
| `body_snapshot` | jsonb | 그 시점의 초안 전체(고친 서술 칸 + Spring이 채운 칸). 대표 글·대상 글은 API의 `Post`와 같은 공개 형식(발췌 200자, 내부 ID)으로만 저장하고 원문 전체와 구글 플레이 리뷰 ID는 넣지 않는다(NFR-04). |
| `basis_snapshot` | jsonb | 근거 ID 목록: 이슈, 조항, 변경 항목, 대표 글 |
| `counts_snapshot` | jsonb null | 마켓별 전후 분자·분모·기간·판정, 채널별 건수, 글 수, 빠진 정보 키별 n·m. `PREP_ITEM`이면 그 항목의 `basis_counts` 복사본이고, `basis_type`이 `PAST_ISSUE`가 아니면 null. `target_type = DRAFT`인 기록의 채널별 건수는 API 1.4의 `approval.channelCountsAtDecision`으로, 글 수는 `postCountAtDecision`으로, 마켓별 전후 값은 `countsAtDecision`으로 내려준다. |
| `counts_version` | text null | 승인 요청에 온 집계 식별값. `target_type = DRAFT`면 필수, `PREP_ITEM`이면 null(근거 건수가 고정 값이라 검사하지 않음, API 1.5) |
| `reject_reason_code` | text null | `WRONG_ISSUE` / `INSUFFICIENT_EVIDENCE` / `WRONG_CONTENT` / `NOT_NEEDED` / `OTHER` |
| `reject_reason_text` | text null | `OTHER`면 필수 |
| `decided_at` | timestamptz | |
| `superseded` | boolean | 같은 대상에 더 새로운 기록이 있나 |

- 검사: `draft_id`와 `prep_card_item_id` 중 정확히 하나만 있다.
- 검사: `target_type = 'DRAFT'`이면 `counts_version`과 `counts_snapshot`이 있다.
- 유일(부분): (`visitor_id`, `draft_id`)와 (`visitor_id`, `prep_card_item_id`)는 `superseded = false`인 행이 하나뿐이다.
- 이 표의 행은 고치지 않는다. 바뀌는 것은 `superseded`뿐이다.
- 초안과 항목의 현재 상태는 `superseded = false`인 행으로 정한다. 없으면 `PENDING`. `ANSWER` 초안은 `visitor_resolution` 아래 규칙을 따른다.

**`visitor_resolution`** — 해결 확인 (2순위, FR-38~39)
| 열 | 형 | 설명 |
|---|---|---|
| `visitor_id` | text FK → visitor | PK의 일부 |
| `issue_id` | text FK → issue | PK의 일부 |
| `memo` | text null | 예: 고쳐진 버전 |
| `resolved_at` | timestamptz | |
| `cancelled_at` | timestamptz null | 취소했으면 그 시각. 다시 확인하면 null로 되돌리고 `resolved_at`을 고친다 |

- `ANSWER` 초안의 상태는 아래 순서로 계산한다. ① `action = APPROVE` 기록이 있으면 `APPROVED`(취소·재확인과 관계없이 유지). ② 해결 확인이 취소됐으면(`cancelled_at`이 있으면) `CANCELLED`. ③ `superseded = false`인 `REJECT` 기록 중 `decided_at`이 현재 `resolved_at` 이후인 것이 있으면 `REJECTED`. ④ 그 밖은 `PENDING`. 이전 회차의 반려 기록은 지우지 않는다.
- 결정할 답변 초안이 0건인 이슈는 해결 확인 뒤 `RESOLVED`에 머문다. 승인 없이 `ANSWERED`가 되지 않는다(NFR-06).

방문자가 만든 이슈는 `issue` 표에 `origin = 'VISITOR'`, `visitor_id`로 들어간다. 되돌리기(기능명세서 4.6)는 `visitor_id`가 그 방문자인 행을 여섯 표(`visitor_replay`, `visitor_post_move`, `visitor_release_note`, `approval_record`, `visitor_resolution`, `issue`)에서 지운다.

## 5. 세어서 만드는 값

| 값 | 계산에 쓰는 표 |
|---|---|
| 방문자에게 보이는 소속 | `issue_membership` + `visitor_replay`(실시간 판정 또는 `post_judgment.issue_id`) + `visitor_post_move` |
| 방문자에게 보이는 글 상태(`result`, `issueId`, `holdReason`) | ① `INITIAL`·`NONE` 글은 `post_judgment` 값(없으면 `UNPROCESSED`). `PENDING` 글은 그 방문자의 `visitor_replay`가 없으면 보이지 않고(보류함·건수에서도 빠짐), 있으면 `live_result`의 판정, 이 값이 비어 있으면 `post_judgment` 값. ② 그 위에 그 방문자의 마지막 `visitor_post_move`를 적용한다. `to_state = ISSUE`면 `ATTACHED`·`to_issue_id`·`holdReason` null, `OTHER`면 `NOT_GROUPED`·`issueId` null·`holdReason` null. 보류 건수, 보류함 목록, `OTHER` 이동 가능 여부는 이 값을 쓴다. 분모는 이 값과 관계없이 C-5대로 센다 |
| 분모 | `post`(REVIEW, 앱·마켓·기간) |
| 분자, 판정, 기간 겹침, 기준 업데이트 | 위 소속 + `post` + `app_update` + `app_market` + 설정의 처리 범위(`processedFrom`/`processedTo`, `app.processed`) |
| 영향 버전, 버전 미상 | 위 소속 + `post.app_version` |
| 이슈 긴급도 | 위 소속(그 방문자에게 보이는 묶인 글) + `post_judgment.urgency`의 최댓값(긴급도 순위로 비교). 글이 0건이거나 값이 있는 글이 없으면 null("긴급도 없음"). `snapshot?at=basis`에서는 `issue_membership`(초기 소속)만으로 센다. 저장하지 않는다(FR-48) |
| "긴급 높음(묶이지 않음)" 목록과 건수 | 같은 앱에서 방문자에게 보이는 글 상태가 `NOT_GROUPED`이고 `post_judgment.urgency = HIGH`인 글. 버그 증상이 없어 이슈에 넣지 않은 글과 그 방문자가 "그 외로 닫기" 한 글이 모두 들어간다. `UNPROCESSED` 글과 재생하지 않은 `PENDING` 글은 빠진다. 목록과 건수는 같은 글 집합이고 건수는 채널별로 센다(목록 `total` = 건수의 리뷰 + 문의) |
| 묶지 않은 글 전체 목록(D-36) | 같은 앱에서 방문자에게 보이는 글 상태가 `NOT_GROUPED`인 글 전부. 긴급도와 상관없고, 그 방문자가 "그 외로 닫기" 한 글도 들어간다. `UNPROCESSED` 글과 재생하지 않은 `PENDING` 글은 빠진다. 정렬은 보류함과 같다(긴급도 순위 → 날짜 늦은 순 → 글 ID 순). 타임라인의 "묶지 않은 글" 건수도 같은 글 집합을 채널별로 센다(목록 `total` = 건수의 리뷰 + 문의). 저장하지 않는다 |
| "정정 전 기준"(`summaryStale`, `manualStale`, `impact.stale`) | 이슈의 현재 소속 글 집합이 (`issue_membership` + 그 방문자의 `visitor_replay`) 집합과 다르면 true. `visitor_post_move` 기록이 있어도 집합이 같으면 false |
| 빠진 정보 n·m | 위 소속 + `post_info_check` + `manual_clause.target_channels`. n은 `target_channels`로 센 대상 글 수 |
| 업데이트 상태 | `app_update.base_date` + 설정의 데모 기준일 |
| 이슈 상태 | `approval_record`(TICKET) + `visitor_resolution` + `approval_record`(ANSWER). `ANSWERED` 판단에는 4장 `visitor_resolution` 아래 규칙으로 계산한 현재 회차의 상태만 쓴다 |
| 초안·항목 상태 | `approval_record` |
| 답변 초안이 있는 글(2순위) | 위 소속 중 `draft`(ANSWER)의 (`issue_id`, `post_id`)가 현재 소속과 같은 글. 나머지 글은 "초안 없음(정정·재생으로 붙은 글)"이고 `ANSWERED` 판단에서 뺀다. 이 조건에 맞지 않는 `ANSWER` 초안은 단건 조회·결정·일괄 승인에서도 보이지 않는 초안으로 다룬다(API 404, D-29). |
| 준비 카드 상태 | 항목 상태들 |
| 준비 카드가 보이는가 | `visitor_release_note` |
| `countsVersion` | 기준 업데이트 ID·기간·분자·분모·판정·채널별 건수·영향 버전·빠진 정보 키별 n·m의 해시 |
| 이슈 `typeLabel` | 상수 `BUG`(1순위) |

정렬 규칙(FR-48):

- 긴급도 순위는 `HIGH` > `NORMAL` > `LOW` > null(맨 뒤). 코드가 순위 숫자로 바꿔 비교한다. `urgency` 열의 글자순 정렬이나 `MAX`는 쓰지 않는다.
- 보류함과 묶이지 않은 글 목록: 긴급도 순위 → 날짜(`posted_on`) 늦은 순 → 글 ID 오름차순.
- 묶인 글 목록: 날짜 늦은 순 → 글 ID 오름차순.
- 타임라인의 한 업데이트 아래 이슈와 "업데이트에 묶이지 않은 이슈": 이슈 긴급도 순위 → 그 방문자에게 보이는 글 수(리뷰 + 문의) 많은 순 → 이슈 ID 순. 업데이트 순서 자체는 기준일 순 그대로다.

## 6. 요구사항 대응

| 요구사항 | 표 |
|---|---|
| FR-01~05 | `app`, `app_market`, `app_update`, `change_item` |
| FR-06~11 | `release_note`, `prep_card`, `prep_card_item`, `visitor_release_note`, `approval_record` |
| FR-14~21, FR-48 | `post`, `post_judgment`, `issue`, `issue_membership`, `visitor_replay`, `visitor_post_move`, `run`, `run_step` |
| FR-22~26 | `post`, `app_market`, `app_update`, `issue_impact` (건수는 저장하지 않음) |
| FR-27~29 | `manual_clause`, `post_info_check`, `issue_impact.clause_ids`, `issue_action` |
| FR-30, FR-32~37 | `draft`, `approval_record`, `visitor` |
| FR-38~41 | `visitor_resolution`, `draft`(ANSWER), `approval_record` |
| FR-42 | `post_summary`, `post.excerpt_ko`(2순위) |
| NFR-02, NFR-03, NFR-04 | `synthetic` 열, 계정 표 없음, `post.body`·`post.source_ref` |
| NFR-11 | `run`, `run_step`, `post_judgment.issue_summary_after` |

## 7. 스스로 정한 것

- 저장소를 PostgreSQL 하나로 정했다. 리뷰 원문을 저장소에 올릴 수 없어서, 배포 서버가 원문을 파일이 아니라 DB에서 읽게 하려는 것이다. 어느 호스팅을 쓸지는 구현 때 정한다.
- 방문자 상태의 보존 기간을 30일로 정했다.
- 승인 기록은 대상 종류별 표로 나누지 않고 `approval_record` 하나에 둔다.
- 방문자가 만든 이슈를 따로 표로 두지 않고 `issue.origin`으로 구분한다.
