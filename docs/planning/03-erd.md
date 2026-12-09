# 업데이트 운영 에이전트 — ERD (데이터 모델)

- 작성일: 2026-12-10
- 기준: [요구사항 명세서](01-requirements.md), [기능명세서](02-functional-spec.md). 상태 값과 이름은 기능명세서 2장과 같다.
- 이 데이터는 모두 Spring(backend)이 가진다. RAG 서버는 검색용 색인만 따로 가지며 이 표들을 읽거나 쓰지 않는다(NFR-17).
- 저장소: PostgreSQL 하나. 표 이름과 열 이름은 `snake_case`, API 필드는 같은 이름의 `camelCase`다.

## 1. 원칙

1. **고정 데이터와 방문자 상태를 표로 나눈다.** 고정 데이터 표는 시드 처리만 쓰고, 공개 화면의 요청은 방문자 상태 표만 쓴다(FR-37). 방문자 상태 표는 이름이 `visitor_`로 시작하거나 `visitor_id` 열을 가진다.
2. **세어서 나오는 값은 저장하지 않는다.** 전후 건수, 판정, 기준 업데이트, 영향 버전, 빠진 정보 n·m, 업데이트 상태, 이슈 상태, 카드 상태는 요청 때 코드가 계산한다(기능명세서 4.1). 예외는 둘이다: 준비 카드 항목의 근거 건수(근거 기준 시각의 값을 복사), 승인 기록의 건수(승인 당시 값을 복사).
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
    app ||--o{ post : "글"
    app ||--o{ issue : "이슈"

    post ||--o| post_judgment : "처리 결과"
    post ||--o| issue_membership : "초기 소속"
    issue ||--o{ issue_membership : ""
    post ||--o{ post_info_check : "필수 정보 확인"
    manual_clause ||--o{ post_info_check : ""

    issue ||--o| issue_impact : "영향 해석"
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
    draft ||--o{ approval_record : ""
    prep_card_item ||--o{ approval_record : ""
    issue ||--o{ visitor_resolution : ""
```

## 3. 고정 데이터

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
| `seed_role` | text | `INITIAL` / `PENDING`(재생 대기) / `NONE`(처리하지 않는 리뷰) |
| `seed_order` | int null | 초기 글의 처리 순서 |
| `answerable` | boolean | 답변할 수 있나. REVIEW는 `true`, INQUIRY는 시드 값 |
| `synthetic` | boolean | REVIEW `false`, INQUIRY `true` |

- 검사: `channel = 'REVIEW'`이면 `market`이 있고 `synthetic = false`. `channel = 'INQUIRY'`이면 `market`이 null이고 `synthetic = true`.
- 색인: (`package_id`, `channel`, `market`, `posted_on`) — 분모를 셀 때 쓴다.

**`post_judgment`** — 글 한 건의 처리 결과 (기능명세서 3.1). 처리한 글마다 한 행
| 열 | 형 | 설명 |
|---|---|---|
| `post_id` | text PK, FK → post | |
| `type_label` | text null | `BUG` / `ACCOUNT` / `REPORT` / `OTHER` |
| `bug_symptom` | text null | `HAS` / `NONE` / `UNKNOWN` |
| `symptom_ko` | text null | 증상 한 문장 |
| `stage` | text null | 발생 단계 |
| `result` | text | `ATTACHED` / `NEW_ISSUE` / `HOLD` / `NOT_GROUPED` |
| `hold_reason` | text null | `SYMPTOM_UNKNOWN` / `STAGE_UNKNOWN` / `APP_UNKNOWN` / `INVALID_OUTPUT` / `PROCESS_FAILED` |
| `issue_id` | text FK → issue null | 붙은(붙을) 이슈. 재생 대기 글은 재생했을 때 붙을 이슈 |
| `reason` | text null | 묶기 이유 한두 문장 |
| `issue_summary_after` | text null | 재생 대기 글만: 재생 뒤의 이슈 요약 |
| `run_id` | text FK → run | 단계별 과정 |

- `post_judgment`가 없는 REVIEW는 `UNPROCESSED`다.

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

- `PENDING_REPLAY` 이슈는 그 글을 재생한 방문자에게만, `VISITOR` 이슈는 만든 방문자에게만 보인다.

**`issue_membership`** — 고정 데이터의 초기 소속. 초기 글 중 이슈에 묶인 글마다 한 행
| 열 | 형 | 설명 |
|---|---|---|
| `post_id` | text PK, FK → post | 한 글은 한 이슈에만(FR-17) |
| `issue_id` | text FK → issue | |

**`issue_impact`** — 영향 해석 (기능명세서 3.2)
| 열 | 형 | 설명 |
|---|---|---|
| `issue_id` | text PK, FK → issue | |
| `related_change_item_id` | text FK → change_item null | 관련 가능성 항목 |
| `reason` | text | |
| `evidence_insufficient` | boolean | |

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

**`issue_action`** — 다음 할 일과 추가 확인 질문 (FR-29)
| 열 | 형 | 설명 |
|---|---|---|
| `id` | bigserial PK | |
| `issue_id` | text FK → issue | |
| `kind` | text | `QUESTION` / `NEXT_STEP` |
| `text` | text | |
| `clause_id` | text FK → manual_clause | 근거 조항(필수) |
| `seq` | int | 표시 순서 |

### 3.3 초안

**`draft`** — 초안 원본. 방문자가 고친 내용은 승인 기록에 남고 이 표는 바뀌지 않는다
| 열 | 형 | 설명 |
|---|---|---|
| `id` | text PK | 예: `DRF-ISS-001-TICKET` |
| `kind` | text | `TICKET` / `QUESTION` / `ANSWER` / `KNOWN_ISSUE` |
| `issue_id` | text FK → issue | |
| `post_id` | text FK → post null | `ANSWER`만: 답변 대상 글 |
| `lang` | text null | `ANSWER`, `KNOWN_ISSUE`의 본문 언어 |
| `narrative` | jsonb | 고칠 수 있는 서술 칸. 종류별 키는 아래 |

- 유일: (`issue_id`, `kind`, `post_id`).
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
| `run_id` | text FK → run | 생성 과정 |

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
| `basis_reason` | text null | 선택 이유 |
| `basis_counts` | jsonb null | `PAST_ISSUE`일 때: 근거 기준 시각의 마켓별 전후 건수·판정, 채널별 건수 (복사본) |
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

**`run_step`**
| 열 | 형 | 설명 |
|---|---|---|
| `run_id` | text FK → run | PK의 일부 |
| `seq` | int | PK의 일부. 1부터 |
| `step` | text | 글 처리: `TYPE` / `CANDIDATES` / `GROUPING` / `ISSUE_UPDATE` / `IMPACT`. 준비 카드: `READ_NOTE` / `FIND_ISSUES` / `PICK_BASIS` / `BUILD_CARD` |
| `status` | text | `DONE` / `FAILED` / `SKIPPED` |
| `summary` | text | 화면에 보일 결과 한 줄 |
| `gap_ms` | int | 앞 단계가 끝난 뒤 이 단계가 끝날 때까지 걸린 시간 |

- 글 처리 과정은 초기 글도 저장한다. 공개 화면에서 재생하는 것은 재생 대기 글과 준비 카드의 과정이다.

## 4. 방문자 상태

**`visitor`**
| 열 | 형 | 설명 |
|---|---|---|
| `id` | text PK | 브라우저가 만든 UUID |
| `first_seen_at`, `last_seen_at` | timestamptz | 30일 동안 접속이 없으면 그 방문자의 상태를 지운다 |

**`visitor_replay`** — 재생 결과를 반영한 기록 (FR-20)
| 열 | 형 | 설명 |
|---|---|---|
| `visitor_id` | text FK → visitor | PK의 일부 |
| `post_id` | text FK → post | PK의 일부. `seed_role = 'PENDING'`인 글만 |
| `applied_at` | timestamptz | |

- PK가 (방문자, 글)이라 두 번 반영되지 않는다.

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

- 같은 글은 `moved_at`이 가장 늦은 행이 현재 소속이다. 기록은 지우지 않는다.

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
| `body_snapshot` | jsonb | 그 시점의 초안 전체(고친 서술 칸 + Spring이 채운 칸) |
| `basis_snapshot` | jsonb | 근거 ID 목록: 이슈, 조항, 변경 항목, 대표 글 |
| `counts_snapshot` | jsonb | 마켓별 전후 분자·분모·기간·판정, 채널별 건수, 글 수 |
| `counts_version` | text | 승인 요청에 온 집계 식별값 |
| `reject_reason_code` | text null | `WRONG_ISSUE` / `INSUFFICIENT_EVIDENCE` / `WRONG_CONTENT` / `NOT_NEEDED` / `OTHER` |
| `reject_reason_text` | text null | `OTHER`면 필수 |
| `decided_at` | timestamptz | |
| `superseded` | boolean | 같은 대상에 더 새로운 기록이 있나 |

- 검사: `draft_id`와 `prep_card_item_id` 중 정확히 하나만 있다.
- 유일(부분): (`visitor_id`, `draft_id`)와 (`visitor_id`, `prep_card_item_id`)는 `superseded = false`인 행이 하나뿐이다.
- 이 표의 행은 고치지 않는다. 바뀌는 것은 `superseded`뿐이다.
- 초안과 항목의 현재 상태는 `superseded = false`인 행으로 정한다. 없으면 `PENDING`.

**`visitor_resolution`** — 해결 확인 (2순위, FR-38~39)
| 열 | 형 | 설명 |
|---|---|---|
| `visitor_id` | text FK → visitor | PK의 일부 |
| `issue_id` | text FK → issue | PK의 일부 |
| `memo` | text null | 예: 고쳐진 버전 |
| `resolved_at` | timestamptz | |
| `cancelled_at` | timestamptz null | 취소했으면 그 시각. 다시 확인하면 null로 되돌리고 `resolved_at`을 고친다 |

- 답변 초안의 `CANCELLED` 상태는 저장하지 않는다. 해결 확인이 취소된 상태이고 승인 기록이 없으면 `CANCELLED`로 보인다.

방문자가 만든 이슈는 `issue` 표에 `origin = 'VISITOR'`, `visitor_id`로 들어간다. 되돌리기(기능명세서 4.6)는 `visitor_id`가 그 방문자인 행을 여섯 표(`visitor_replay`, `visitor_post_move`, `visitor_release_note`, `approval_record`, `visitor_resolution`, `issue`)에서 지운다.

## 5. 세어서 만드는 값

| 값 | 계산에 쓰는 표 |
|---|---|
| 방문자에게 보이는 소속 | `issue_membership` + `visitor_replay`(→ `post_judgment.issue_id`) + `visitor_post_move` |
| 분모 | `post`(REVIEW, 앱·마켓·기간) |
| 분자, 판정, 기간 겹침, 기준 업데이트 | 위 소속 + `post` + `app_update` + `app_market` |
| 영향 버전, 버전 미상 | 위 소속 + `post.app_version` |
| 빠진 정보 n·m | 위 소속 + `post_info_check` + `manual_clause.target_channels` |
| 업데이트 상태 | `app_update.base_date` + 설정의 데모 기준일 |
| 이슈 상태 | `approval_record`(TICKET) + `visitor_resolution` + `approval_record`(ANSWER) |
| 초안·항목 상태 | `approval_record` |
| 준비 카드 상태 | 항목 상태들 |
| 준비 카드가 보이는가 | `visitor_release_note` |
| `countsVersion` | 분자·분모·판정·채널별 건수·영향 버전의 해시 |

## 6. 요구사항 대응

| 요구사항 | 표 |
|---|---|
| FR-01~05 | `app`, `app_market`, `app_update`, `change_item` |
| FR-06~11 | `release_note`, `prep_card`, `prep_card_item`, `visitor_release_note`, `approval_record` |
| FR-14~21 | `post`, `post_judgment`, `issue`, `issue_membership`, `visitor_replay`, `visitor_post_move`, `run`, `run_step` |
| FR-22~26 | `post`, `app_market`, `app_update`, `issue_impact` (건수는 저장하지 않음) |
| FR-27~29 | `manual_clause`, `post_info_check`, `issue_action` |
| FR-30, FR-32~37 | `draft`, `approval_record`, `visitor` |
| FR-38~41 | `visitor_resolution`, `draft`(ANSWER), `approval_record` |
| NFR-02, NFR-03, NFR-04 | `synthetic` 열, 계정 표 없음, `post.body`·`post.source_ref` |
| NFR-11 | `run`, `run_step`, `post_judgment.issue_summary_after` |

## 7. 스스로 정한 것

- 저장소를 PostgreSQL 하나로 정했다. 리뷰 원문을 저장소에 올릴 수 없어서, 배포 서버가 원문을 파일이 아니라 DB에서 읽게 하려는 것이다. 어느 호스팅을 쓸지는 구현 때 정한다.
- 방문자 상태의 보존 기간을 30일로 정했다.
- 승인 기록은 대상 종류별 표로 나누지 않고 `approval_record` 하나에 둔다.
- 방문자가 만든 이슈를 따로 표로 두지 않고 `issue.origin`으로 구분한다.
