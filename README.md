# ops-assistant-agent

앱 서비스 운영자가 매일 받는 유저 글(앱 리뷰, 고객 문의, 신고)을 AI 에이전트가 먼저 처리하는 운영 도우미입니다.
에이전트는 글의 유형을 나누고, 필요한 정보와 사내 규정을 직접 찾아 판단한 뒤, 다음 행동의 초안(버그 티켓, 계정 조치, 제재안, 유저 답변)을 만듭니다. 운영자는 승인·수정·반려만 합니다.

> ENSAPIA × 가천대학교 해커톤 (개발 트랙, 과제 02: AI 에이전트로 서비스 운영 업무 개선하기) 출품작입니다.
> 화면과 데이터의 업데이트 내역, 티켓, 계정 기록, 채팅 로그, 사내 규정은 모두 **데모용 가상 데이터**이며 실제 ENSAPIA의 기록이 아닙니다.

## 구성

| 폴더 | 내용 |
|---|---|
| `backend/` | Java Spring 서버: 에이전트 실행, 조회 도구, 규정 검색(RAG), API (예정) |
| `frontend/` | React 화면: 목록, 처리 과정 실시간 표시, 승인 화면 (예정) |
| `docs/planning/` | 기획 문서: 설계(`00-design.md`), 조사 근거(`research/`), 이후 요구사항·기능·ERD·API 명세 |
| `review-analysis/` | 문제 정의 근거: 구글 플레이 공개 리뷰 수집·분류 스크립트와 결과 |

## 문제 정의 근거 데이터 (`review-analysis/`)

- `reviews_gp.csv`: ENSAPIA 앱 7개의 구글 플레이 공개 리뷰 3,229건 (작성자 정보는 수집하지 않음)
- `sample150_labeled.csv`: 별점 1~2점 리뷰 150건을 사람이 직접 분류한 결과 (라벨 기준은 `labels.py`)
- 다시 수집하려면:

```bash
cd review-analysis && python3 -m venv .venv && .venv/bin/pip install -r requirements.txt && .venv/bin/python collect_gp.py
```
