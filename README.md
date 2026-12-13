<div align="center">

# 업데이트 운영 에이전트

**릴리스 노트가 올라오면, 지난 이슈 기록을 근거로 대응을 미리 준비합니다.**

게임 업데이트 전에는 대응 준비 카드를 만들고, 출시 뒤에는 앱 리뷰와 고객 문의에서 늘어난 문제를 찾아<br/>
한국·일본 제보를 하나의 이슈로 묶어 개발팀 티켓 초안까지 만듭니다. 운영자는 승인·수정·반려만 합니다.

[소개 자료 (PDF)](docs/intro/intro.pdf) · [시연 영상 (2분 23초)](https://drive.google.com/file/d/1fAdXbTDU_1lhYNAqLJB2JOAx2h5saQEp/view?usp=sharing) · [설계 문서](docs/planning/00-design.md) · [API 명세서](docs/planning/04-api.md)

![Java 21](https://img.shields.io/badge/Java-21-437291)
![Spring Boot 4.2](https://img.shields.io/badge/Spring_Boot-4.2-6DB33F)
![Python 3.12](https://img.shields.io/badge/Python-3.12-3776AB)
![FastAPI](https://img.shields.io/badge/FastAPI-RAG-009688)
![React](https://img.shields.io/badge/React-Vite_·_TypeScript-61DAFB)
![Claude](https://img.shields.io/badge/Claude-opus--5--5-D97757)

</div>

> ENSAPIA × 가천대학교 해커톤 (개발 트랙, 과제 02: AI 에이전트로 서비스 운영 업무 개선하기) 출품작입니다.
> 앱 리뷰를 뺀 문의, 업데이트 내용, 업무 매뉴얼은 모두 **데모용 가상 데이터**이며 실제 ENSAPIA의 기록이나 규정이 아닙니다.

![이슈 목록 화면: 업데이트 3.1.0 아래에 묶인 이슈와 전후 건수](docs/intro/screens/issues.png)

## 한눈에 보기

| | |
|---|---|
| **무엇을** | 업데이트(버전, 가챠, 이벤트)를 기준점으로 운영자의 출시 전 준비와 출시 후 대응을 돕습니다 |
| **어떻게** | 지난 이슈와 업무 매뉴얼을 RAG로 찾고, Claude가 판단하고, 건수는 코드가 셉니다 |
| **원칙** | 모든 판단에 근거를 붙이고, 근거가 없으면 "근거 없음"으로 남기며, 사람이 승인하기 전에는 아무것도 완료되지 않습니다 |
| **데이터** | 실제 구글 플레이 공개 리뷰 + 데모용 가상 데이터(문의, 업데이트 내용, 업무 매뉴얼) |

**목차:** [왜 만드나요](#왜-만드나요) · [어떻게 동작하나요](#어떻게-동작하나요) · [시연 사례](#시연-사례-실제-리뷰에서-찾은-업데이트-영향) · [시연 영상](#시연-영상) · [구조](#구조) · [폴더](#폴더) · [로컬에서 실행](#로컬에서-실행) · [배포](#배포) · [데이터](#데이터) · [팀](#팀)

---

## 왜 만드나요

고객 문의 도구(Zendesk 등)와 사내 메신저(Slack 등)의 AI 기능은 이미 많은 일을 합니다. 문의 요약, 비슷한 문의 찾기, 병합 후보 제안, 대화 요약 같은 일이에요.

그런데 모바일 게임 운영은 **업데이트**(버전, 가챠, 이벤트)가 일의 단위이고, 운영자의 일은 업데이트가 나가기 전부터 시작돼요. 이번 변경과 관련 있는 지난 이슈를 고르고, 근거를 확인하고, 출시 전에 개발팀에 물어볼 것을 쓰는 일은 여전히 사람이 합니다.

| 시점 | 운영자가 하는 일 | 이 에이전트 |
|---|---|---|
| 업데이트 전 | 릴리스 노트를 읽고, 지난번 문제를 떠올리고, 예상 문의와 답변을 준비 | 지난 이슈 기록을 근거로 **대응 준비 카드** 작성 |
| 업데이트 후 | 무엇이 늘었는지, 한국·일본 제보가 같은 문제인지 판단하고 개발팀에 전달 | 전후 건수 비교, 이슈 묶기, 티켓 초안 |
| 수정 후 | 해결을 확인하고 제보자에게 알림 | 제보자 답변 초안 |

이 에이전트는 새 릴리스 노트의 변경 항목마다 지난 한국·일본 제보와 매뉴얼을 찾아, 운영자가 승인할 출시 전 확인 요청을 만듭니다. 모든 판단은 근거와 함께 사람에게 보여 줍니다.

## 어떻게 동작하나요

```mermaid
flowchart LR
    N["릴리스 노트<br/>(예정 업데이트)"] --> P["대응 준비 카드<br/>예상 문의 · 답변 템플릿 · 사전 확인 요청"]
    P --> H0{"운영자 승인<br/>→ 준비됨"}
    R["출시"] --> D
    A["고객 문의"] --> D
    B["앱 리뷰"] --> D
    D["같은 문제로 묶기<br/>(한국어·일본어)"] --> E["업데이트 전후 건수 비교<br/>관련 가능성 있는 변경 항목"]
    E --> F["업무 매뉴얼과 대조<br/>빠진 정보 · 다음 할 일"]
    F --> G["초안 만들기<br/>개발팀 티켓 · 확인 질문"]
    G --> H{"운영자 승인"}
    E -. "이슈 기록과 전후 건수가 다음 준비 카드의 근거" .-> P
    D --> I["운영자가 해결 확인 → 제보자 답변 초안<br/>(2순위)"]
```

| 단계 | 에이전트가 하는 일 |
|---|---|
| 업데이트 전 준비 | 릴리스 노트의 변경 항목마다 예상 문의, 답변 템플릿(한국어·일본어), 개발팀 사전 확인 요청을 만듦. 항목마다 **지난 이슈나 매뉴얼 조항을 근거**로 붙이고, 근거가 없으면 없다고 표시 |
| 업데이트 영향 | 업데이트 전후 같은 기간의 제보 수를 **코드가** 세고(분모 포함), 어느 변경 항목과 관련 가능성이 있는지 Claude가 판단 |
| 묶기 | 새 글을 기존 이슈에 붙일지, 새 이슈로 만들지, 보류할지 **이유와 함께** 판단. 같은 앱·같은 증상이면 언어가 달라도 묶음 |
| 매뉴얼 대조 | 업무 매뉴얼을 검색해 빠진 정보, 확인 질문, 다음 할 일을 **근거 조항**과 함께 안내 |
| 초안 | 개발팀 티켓, 확인 질문, 해결 후 유저 답변(원문 언어 + 한국어 번역) |
| 승인 | 사람이 승인하기 전에는 어떤 조치도 "완료"가 되지 않음 |

티켓 생성, 사전 확인 요청, 답변 발송은 실제 Zendesk·Slack·앱 마켓으로 보내지 않고 **데모 안에 기록만** 합니다.

## 시연 사례: 실제 리뷰에서 찾은 업데이트 영향

리블리 아일랜드(일본 마켓) **3.1.0** 업데이트(추정 출시일 2026-11-17, 그 버전의 첫 리뷰 기준) 전후 14일의 실제 리뷰를 셌습니다.

| 기간 | "오류로 타이틀 화면으로 튕김" 리뷰 (일본 마켓) |
|---|---|
| 출시 전 14일 | 23건 중 **0건** |
| 출시 후 14일 | 28건 중 **5건** (시드 확정표 기준, [seed-plan-summary.md](docs/planning/seed-plan-summary.md) ③) |

1. 업데이트 타임라인에서 3.1.0 아래 이슈 카드가 보입니다.
2. 새 한국어 문의 "GLL 들어가면 튕겨요"가 들어오면, 에이전트가 일본어 리뷰들이 묶인 이슈에 붙이고 이유를 보여 줍니다. 비슷하지만 다른 "시간 갱신 실패" 글은 다른 이슈로 보냅니다.
3. 카드에서 전후 건수, 관련 가능성이 있는 업데이트 항목, 빠진 정보, 다음 할 일을 확인하고 티켓 초안을 승인합니다.
4. 다음 업데이트의 릴리스 노트가 올라오면 에이전트가 준비 카드를 만듭니다. "유료 구역 신규 이벤트" 항목은 세 가지를 나눠 보여 줍니다.
   - 관측한 사실(실제 리뷰): 3.1.0 전후로 "타이틀 복귀 오류" 제보가 0/23건 → 5/28건
   - 데모에서 연결한 변경(가상): 3.1.0의 유료 구역 무료 체험 이벤트. 관련 "가능성"으로만 표시
   - 이번 조치: 개발팀에 신규 이벤트 입장·이동 테스트 확인 요청, 답변 템플릿 준비

   관련 없는 변경 항목에는 지난 이슈를 억지로 붙이지 않고 "근거 없음: 일반 점검"으로 남깁니다.

릴리스 노트 **내용**과 예정 업데이트, 문의는 데모용 가상 데이터입니다.

## 시연 영상

[시연 영상 보기 (2분 23초, 1080p, 한국어 내레이션과 자막)](https://drive.google.com/file/d/1fAdXbTDU_1lhYNAqLJB2JOAx2h5saQEp/view?usp=sharing)

| 순서 | 영상에서 보이는 화면 |
|---|---|
| 1 | 준비 카드: 에이전트가 만든 결과부터 보여 줌 |
| 2 | 이슈 목록: 3.1.0 업데이트 전후 건수 |
| 3 | 수집함: 새 한국어 문의가 일본어 리뷰 이슈에 붙는 과정 |
| 4 | 보류함: 증상을 알 수 없는 글 |
| 5 | 이슈 상세: 빠진 정보, 다음 할 일, 근거 조항 |
| 6 | 개발팀 티켓 초안과 승인 |
| 7 | 준비 카드: 3.3.0 릴리스 노트, 근거 있는 항목과 "근거 없음" 항목, 승인 |

<p align="center"><img src="docs/intro/screens/prep-card.png" alt="준비 카드 항목: 관측한 사실, 연결한 변경, 이번 조치" width="560"/></p>

## 구조

시드 데이터는 미리 처리해 저장하고, 공개 화면은 저장된 결과와 처리 과정을 재생합니다. 재생 대기 글의 "새 글 넣기"만 실시간 모드에서 RAG·Claude를 불러 처리하며, 꺼져 있거나 실패·한도 초과면 저장된 과정을 재생합니다. 그래서 동작 방식이 두 가지입니다.

**시드 처리** (운영자가 서버에서 명령으로 실행. Claude와 RAG를 실제로 호출)

```mermaid
flowchart LR
    SEED["시드 데이터<br/>data/seed"] --> BE["Spring<br/>backend/"]
    BE -- HTTP --> RAG["Python RAG 서버<br/>rag/"]
    BE --> LLM["Claude<br/>(API 또는 Claude CLI)"]
    RAG --> S1["업무 매뉴얼 검색"]
    RAG --> S2["비슷한 글 검색"]
    BE --> DB[("PostgreSQL<br/>처리 결과와 과정 저장")]
```

**공개 화면** (저장된 결과 조회·재생. 새 글 넣기의 실시간 모드에서만 Claude와 RAG를 호출하며 방문자 하루 2회·서버 하루 30회 한도가 있음)

```mermaid
flowchart LR
    FE["React<br/>frontend/"] -- "HTTP / SSE" --> BE["Spring<br/>backend/"]
    BE --> DB[("PostgreSQL<br/>저장된 결과 · 방문자별 승인 상태")]
    BE -. "새 글 넣기 실시간 모드만" .-> RAG["RAG 서버 · Claude"]
```

- 프론트는 Spring만 호출합니다.
- Spring이 업데이트 타임라인, 이슈, 건수 계산, 초안, 승인 기록을 관리합니다. 판단은 시드 처리와 실시간 새 글 넣기 때 Claude에 맡기고 그 결과와 과정을 저장합니다.
- RAG 서버는 검색만 합니다. 한국어와 일본어 글을 함께 다룹니다. 시드 처리와 실시간 새 글 넣기 때 쓰입니다.
- 승인·수정·반려 상태는 방문자별로 따로 저장합니다.

| 영역 | 기술 | 담당 |
|---|---|---|
| `backend/` | Java 21, Spring Boot 4.2.0, Claude API | 정수 |
| `rag/` | Python 3.12, FastAPI | 건희 |
| `frontend/` | React, Vite, TypeScript, Tailwind | 건희 |
| `docs/planning/` | 기획 문서 | 정수 |

## 폴더

| 폴더 | 내용 |
|---|---|
| [`docs/planning/`](docs/planning/) | 기획 문서. [아이디어·설계 결정](docs/planning/00-design.md), [요구사항 명세서](docs/planning/01-requirements.md), [기능명세서](docs/planning/02-functional-spec.md), [ERD](docs/planning/03-erd.md), [API 명세서](docs/planning/04-api.md), [백엔드 구현 계획](docs/planning/05-backend-plan.md), [시드 확정표 요약](docs/planning/seed-plan-summary.md), [조사 근거](docs/planning/research/2026-12-05-problem-research.md). 폴더 사이의 약속은 API 명세서(04) 하나이며, 계약이 바뀌면 문서를 먼저 고칩니다 |
| [`data/seed/`](data/seed/) | 시드 데이터: 앱 목록, 가상 문의, 업데이트 내역, 가상 업무 매뉴얼 (실제 리뷰 원문은 없음) |
| [`review-analysis/`](review-analysis/) | 실제 구글 플레이 공개 리뷰의 수집·분류 스크립트와 라벨 (App Store 수집 스크립트 `collect_appstore.py`도 있으나 분석에는 쓰지 않음. 리뷰 원문은 저장소에 없음) |
| [`backend/`](backend/), [`rag/`](rag/), [`frontend/`](frontend/) | 각 서버 |
| [`deploy/`](deploy/) | 서버 자동 배포 스크립트 ([설명](deploy/README.md)) |
| [`CONVENTION.md`](CONVENTION.md) | 이슈, 브랜치, 커밋, PR, 코드 규칙 |
| [`AGENTS.md`](AGENTS.md) | 이 저장소에서 일하는 AI 코딩 에이전트 공통 지침 |

## 진행 상황

- [x] 아이디어·설계 결정 ([00-design.md](docs/planning/00-design.md))
- [x] 요구사항 명세서 ([01-requirements.md](docs/planning/01-requirements.md))
- [x] [기능명세서](docs/planning/02-functional-spec.md)
- [x] [ERD](docs/planning/03-erd.md)
- [x] [API 명세서](docs/planning/04-api.md)
- [ ] 구현 (진행 중. 뼈대 배포 → 업데이트 영향·이슈 묶기·매뉴얼 대조·초안·준비 카드 → 해결 확인과 답변·번역)
- [x] [시연 영상](https://drive.google.com/file/d/1fAdXbTDU_1lhYNAqLJB2JOAx2h5saQEp/view?usp=sharing) (2분 23초)
- [x] 소개 PDF ([docs/intro/intro.pdf](docs/intro/intro.pdf))

## 로컬에서 실행

각 폴더를 따로 실행합니다. 세 서버를 모두 띄울 필요는 없습니다. API 키는 환경 변수에만 두고 저장소에 넣지 않습니다(`.env`는 커밋하지 않습니다).

<details>
<summary>폴더별 실행 방법 펼치기</summary>

- **rag/**: [`rag/README.md`](rag/README.md)에 준비, 환경 변수, 키 없이 예시 파일로 띄우는 방법, 테스트가 있습니다.
- **backend/**: Java 21과 PostgreSQL이 필요합니다. 데이터베이스 접속 값은 환경 변수(`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`)로 줍니다. 그 밖의 값(`ANTHROPIC_API_KEY`, `RAG_BASE_URL`, `RAG_INTERNAL_TOKEN`, `CORS_ALLOWED_ORIGINS`)은 `backend/.env.example`에 있고, Claude 호출 방법은 `LLM_PROVIDER`(기본 `api`)로 고릅니다. 테스트는 실제 Claude와 RAG를 부르지 않는 가짜 구현으로 돕니다.
  ```bash
  cd backend
  ./gradlew test
  ./gradlew bootRun --args='--spring.profiles.active=dev'   # 가짜 어댑터로 서버 실행
  ```
  시드 처리 명령(`load`, `check`, `process`, `verify` 등)은 `seed` 프로필로 실행하며, 실제 Claude와 RAG를 호출하므로 [기획 문서](docs/planning/05-backend-plan.md)를 읽고 서버에서만 돌립니다. Claude 호출 방법은 설정 `ops.llm-provider`(`api` 또는 `cli`)로 고릅니다.
- **frontend/**: Node.js가 필요합니다. `VITE_API_BASE_URL`(예: `http://localhost:8080`)을 비워 두면 가짜 응답으로 동작합니다(`frontend/.env.example`).
  ```bash
  cd frontend
  npm install
  npm run dev     # 개발 서버
  npm test        # 테스트
  npm run lint    # 린트
  npm run build   # 빌드
  ```

</details>

## 배포

`develop` 브랜치에 머지하면 연구실 서버가 주기적으로 새 커밋을 확인해, 검사(CI)가 통과한 경우에만 바뀐 폴더(frontend, rag, backend, 시드 처리)를 순서대로 올립니다. 학교 방화벽 때문에 서버가 밖으로 나가 확인하는 방식입니다. 자세한 흐름과 서버에서 볼 것은 [`deploy/README.md`](deploy/README.md)를 봅니다.

## 데이터

| 데이터 | 종류 | 설명 |
|---|---|---|
| 앱 리뷰 | **실제** | ENSAPIA 앱 5종(한국·일본 마켓을 나눠 7개 조합)의 구글 플레이 공개 리뷰 3,229건. 작성자 정보는 수집하지 않았습니다. 데모에는 최근 1년치를 씁니다. **원문은 저장소에 올리지 않고** 로컬과 배포 서버에만 둡니다 |
| 분류 정답 | 리뷰 ID + 사람 라벨 | 별점 1~2점 리뷰 150건을 직접 분류한 결과 (`sample150_labels.csv`, 기준 `labels.py`). 본문 없이 리뷰 ID와 라벨만 공개합니다. 분류 정확도 측정에 씁니다 |
| 업데이트 버전·출시일 | 실제 리뷰에서 추정 | 버전이 처음 나타난 리뷰 날짜를 출시일로 봅니다. 화면에 "추정"으로 표시합니다 |
| 업데이트 내용, 문의, 업무 매뉴얼 | 가상 | 모든 레코드에 `"synthetic": true`, 화면에 "데모용 가상 데이터" 표시 |

- 실제 리뷰에는 가상 계정 기록을 연결하지 않습니다.
- ENSAPIA 로고와 브랜드 이미지는 쓰지 않습니다.

리뷰 원문을 직접 수집하려면 (기존 파일을 덮어씁니다. 수집 시점에 따라 최신 리뷰가 달라 집계 숫자는 조금 다를 수 있습니다):

```bash
cd review-analysis && python3 -m venv .venv && .venv/bin/pip install -r requirements.txt && .venv/bin/python collect_gp.py
```

## 팀

| 이름 | 역할 |
|---|---|
| 정수 | 기획, Spring 백엔드 |
| 건희 | Python RAG 서버, React 프론트 |
