# RAG 검색 서버

업무 매뉴얼 조항과 비슷한 글(리뷰·문의)을 찾아 **ID와 점수만** 돌려주는 FastAPI 서버다.

- 검색만 한다. 이슈, 소속, 건수, 승인은 저장하지 않으며 상태를 남기지 않는다. 글 본문과 조항 원문도 돌려주지 않는다.
- Spring은 시드 처리와 새 글 넣기의 실시간 모드(04-api.md 2부)에서 부른다. 그 밖의 공개 화면 요청 경로에서는 부르지 않는다.
- 계약(경로, 필드, 오류 형식)은 `docs/planning/04-api.md`의 2부를 따른다. 여기에는 옮겨 적지 않는다.

## 준비

Python 3.12와 가상 환경이 필요하다.

PowerShell 기준:

```powershell
cd rag
py -3.12 -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements-dev.txt
```

bash 기준:

```bash
cd rag
python3.12 -m venv .venv
source .venv/Scripts/activate   # Windows Git Bash. macOS·Linux는 source .venv/bin/activate
pip install -r requirements-dev.txt
```

## 환경 변수

설정은 환경 변수(또는 `rag/.env`)에서 읽는다. 이름과 뜻은 `.env.example`과 같다. `.env`는 만들어 두고 커밋하지 않는다.

| 이름 | 뜻 | 필수 여부 |
|---|---|---|
| `RAG_INTERNAL_TOKEN` | Spring과 공유하는 내부 토큰(헤더 `X-Internal-Token`). 없으면 서버가 시작하지 않는다 | 서버 실행 시 필수 |
| `EMBEDDING_PROVIDER` | `openai`, `local` 또는 `fake`. 기본값 `openai` | 선택 |
| `EMBEDDING_MODEL` | 임베딩 모델 이름. 기본값 `text-embedding-3-large` | 선택 |
| `EMBEDDING_DIMENSIONS` | 임베딩 차원 수. 기본값 `1024` | 선택 |
| `EMBEDDING_BATCH_SIZE` | 임베딩 요청 한 번에 보낼 글 수. 기본값 `100` | 선택 |
| `EMBEDDING_DEVICE` | `local`일 때 모델을 올릴 장치(예: `cuda:0`, `cpu`). 비우면 라이브러리가 고른다(기본) | 선택 |
| `OPENAI_API_KEY` | OpenAI 키. `EMBEDDING_PROVIDER=openai`일 때만 필요(`local`, `fake`는 불필요) | openai일 때 필수 |
| `RAG_POST_IDS_PATH` | 색인 대상 글 목록 `post-ids.csv` 경로 | 색인 시 필수 |
| `RAG_REVIEWS_PATH` | 실제 리뷰 `reviews.csv` 경로 (REVIEW 글이 있을 때) | 색인 시 필수 |
| `RAG_INQUIRIES_PATH` | 가상 문의 `inquiries.jsonl` 경로 (INQUIRY 글이 있을 때) | 색인 시 필수 |
| `RAG_MANUAL_DIR` | 업무 매뉴얼 `*.md` 폴더 경로 | 색인 시 필수 |
| `RAG_INDEX_DIR` | 색인 파일을 두는 폴더. 기본값 `.index` | 선택 |
| `RAG_SEED_PLAN_PATH` | 시드 확정표 CSV 경로(`Settings` 항목). 점검 테스트(`-m live`)에서만 쓴다 | 점검 테스트 시 필수 |

## 키 없이 예시 파일로 띄워 보기

`EMBEDDING_PROVIDER=fake`는 키 없이 응답 모양을 확인하려고 쓰는 가짜 임베딩이다. 검색 품질은 의미가 없다.

PowerShell 기준. 색인 폴더는 임시 폴더로 둔다.

```powershell
cd rag
$env:EMBEDDING_PROVIDER = "fake"
$env:RAG_POST_IDS_PATH = "tests/fixtures/post-ids.csv"
$env:RAG_REVIEWS_PATH = "tests/fixtures/reviews.csv"
$env:RAG_INQUIRIES_PATH = "tests/fixtures/inquiries.jsonl"
$env:RAG_MANUAL_DIR = "tests/fixtures/manual"
$env:RAG_INDEX_DIR = "$env:TEMP\rag-index"
python -m app.build_index

$env:RAG_INTERNAL_TOKEN = "local-dev-token"
uvicorn app.main:app --port 8000
```

bash 기준:

```bash
cd rag
export EMBEDDING_PROVIDER=fake
export RAG_POST_IDS_PATH=tests/fixtures/post-ids.csv
export RAG_REVIEWS_PATH=tests/fixtures/reviews.csv
export RAG_INQUIRIES_PATH=tests/fixtures/inquiries.jsonl
export RAG_MANUAL_DIR=tests/fixtures/manual
export RAG_INDEX_DIR=/tmp/rag-index
python -m app.build_index

export RAG_INTERNAL_TOKEN=local-dev-token
uvicorn app.main:app --port 8000
```

다른 터미널에서 세 엔드포인트를 호출한다. 요청 본문은 ASCII 문자로 적었다. 한글을 쓰려면 UTF-8 파일로 저장해 `--data-binary @파일`로 보낸다.

PowerShell 기준 (`Invoke-RestMethod`를 쓴다. Windows PowerShell 5.1에서는 `curl.exe`에 JSON을 한 줄로 넘기면 큰따옴표가 사라져 400이 난다):

```powershell
$headers = @{ "X-Internal-Token" = "local-dev-token" }

Invoke-RestMethod -Uri http://127.0.0.1:8000/rag/v1/health -Headers $headers

Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8000/rag/v1/search/posts -Headers $headers `
  -ContentType "application/json" `
  -Body '{"text":"game crashes on entering area","package_id":"jp.cocone.livly","top_k":3,"exclude_post_ids":["Q-001"]}'

Invoke-RestMethod -Method Post -Uri http://127.0.0.1:8000/rag/v1/search/manual -Headers $headers `
  -ContentType "application/json" `
  -Body '{"query":"bug report required info","top_k":3}'
```

bash 기준:

```bash
curl -H "X-Internal-Token: local-dev-token" http://127.0.0.1:8000/rag/v1/health

curl -X POST -H "X-Internal-Token: local-dev-token" -H "Content-Type: application/json" \
  -d '{"text":"game crashes on entering area","package_id":"jp.cocone.livly","top_k":3,"exclude_post_ids":["Q-001"]}' \
  http://127.0.0.1:8000/rag/v1/search/posts

curl -X POST -H "X-Internal-Token: local-dev-token" -H "Content-Type: application/json" \
  -d '{"query":"bug report required info","top_k":3}' \
  http://127.0.0.1:8000/rag/v1/search/manual
```

확인이 끝나면 서버를 `Ctrl+C`로 끈다.

## 키 없이 로컬 모델로 돌리기

`EMBEDDING_PROVIDER=local`은 OpenAI 키 없이 내 컴퓨터에서 sentence-transformers 모델(`BAAI/bge-m3`, 한국어·일본어 지원)로 임베딩을 만든다. `fake`와 달리 검색 품질이 의미 있다.

```bash
cd rag
pip install -r requirements-local.txt
export EMBEDDING_PROVIDER=local
export EMBEDDING_MODEL=BAAI/bge-m3
export EMBEDDING_DIMENSIONS=1024
python -m app.build_index
```

PowerShell에서는 `export` 대신 `$env:이름 = "값"`으로 넣는다.

- `requirements-local.txt`는 PyTorch를 함께 설치하므로 용량이 크다. 로컬 모델을 쓸 때만 설치한다.
- 처음 실행하면 Hugging Face에서 모델(약 2GB)을 내려받는다. 이후에는 내려받은 파일을 쓴다.
- GPU가 있으면 자동으로 쓰고, 없으면 CPU로 계산한다.
- 모델이 다르면 벡터를 서로 비교할 수 없다. 모델을 바꾸면 반드시 `python -m app.build_index`로 색인을 다시 만든다. 다시 만들지 않으면 검색이 `503 index not ready`로 답한다.

## 진짜 파일로 색인하기

비공개 파일(`reviews.csv`, `post-ids.csv`)은 **저장소 밖 경로**에 둔다. 예: `C:/ops-private/`. 만약을 위해 `rag/.gitignore`가 `rag/` 안의 `*.csv`, `*.jsonl`(`tests/fixtures` 제외)을 무시하지만, 그것에 기대지 말고 저장소 밖에 둔다. 아래 경로는 `rag/` 폴더에서 실행한다고 보고 적었다. 환경 변수 경로만 바꾸고 색인을 다시 만든다. 실제 임베딩을 쓰려면 `EMBEDDING_PROVIDER=openai`와 `OPENAI_API_KEY`를 설정한다.

```powershell
$env:EMBEDDING_PROVIDER = "openai"
$env:OPENAI_API_KEY = "<운영자가 넣는 키>"
$env:RAG_POST_IDS_PATH = "C:/ops-private/post-ids.csv"
$env:RAG_REVIEWS_PATH = "C:/ops-private/reviews.csv"
$env:RAG_INQUIRIES_PATH = "../data/seed/inquiries.jsonl"
$env:RAG_MANUAL_DIR = "../data/seed/manual"
python -m app.build_index
```

점검 테스트용 시드 확정표는 `$env:RAG_SEED_PLAN_PATH = "../docs/planning/seed-plan.csv"`로 가리킨다.

- 색인은 `RAG_INDEX_DIR` 안의 `index.npz` **파일 하나**다(벡터와 메타가 함께 들어 있고 글 본문은 없다). 새 색인은 임시 파일에 쓴 뒤 한 번에 바꿔 끼우므로, 서버가 떠 있는 동안 다시 만들어도 옛것과 새것이 섞이지 않는다.
- 시드 파일이 바뀌면 `python -m app.build_index`를 다시 돌린다. 서버는 색인 파일이 바뀌면 다음 요청에서 다시 읽으므로 재시작하지 않아도 된다.
- 색인은 만든 때와 같은 `EMBEDDING_PROVIDER`·`EMBEDDING_MODEL`·`EMBEDDING_DIMENSIONS`로만 읽힌다. 이 셋 중 하나라도 다르면 검색은 `503 index not ready`로 답한다. 이때는 색인을 다시 만든다.
- 서버를 띄운 뒤 `GET /rag/v1/health`의 `post_count`가 `post-ids.csv`의 데이터 행 수와 같은지 확인한다. `clause_count`는 매뉴얼 조항 수다.

## 테스트

```powershell
cd rag
python -m pytest -q
```

기본 실행은 `-m "not live"`라서 실제 임베딩 API를 부르지 않는다. 단위 테스트는 가짜 임베딩만 쓴다.

실제 임베딩 점검(`live` 표시 테스트)은 실제 임베딩 키로 진짜 시드 파일을 검색해 본다.

```powershell
python -m pytest -m live -s --tb=short
```

- 설정은 환경 변수나 `rag/.env` 어느 쪽에서든 읽는다: `OPENAI_API_KEY`, `EMBEDDING_PROVIDER`(fake가 아닌 값), `RAG_POST_IDS_PATH`, `RAG_REVIEWS_PATH`, `RAG_INQUIRIES_PATH`, `RAG_MANUAL_DIR`, `RAG_SEED_PLAN_PATH`, `RAG_INDEX_DIR`. `RAG_INTERNAL_TOKEN`은 없으면 테스트용 값을 쓴다.
- `EMBEDDING_PROVIDER`가 `fake`이면 건너뛴다. `openai`인데 키가 없어도 건너뛴다. `local`은 키가 필요 없어 그대로 돈다.
- 키가 있는데 경로 설정이 없거나 파일·색인(`index.npz`)이 없으면 건너뛰지 않고 **실패**한다. 점검이 조용히 건너뛰어져 통과처럼 보이면 안 되기 때문이다. 실패 메시지에는 설정 이름만 나온다.
- 출력되는 글 ID, 조항 ID, 점수를 PR 본문에 옮겨 적는다. 글 본문은 출력되지 않는다.

## 지킬 것

- `.env`, 실제 리뷰(`reviews.csv`), `post-ids.csv`, 색인 폴더(`.index/`)를 커밋하지 않는다. 비공개 CSV는 저장소 밖 경로에 두고, 파일을 옮길 때마다 `git status`로 확인한다. `.env`와 `.index/`는 `.gitignore`에 있다.
- 로그와 예외 메시지에 글 본문을 찍지 않는다. ID만 남긴다.
- 키와 토큰은 환경 변수로만 넣는다. 코드, 테스트, README에 실제 값을 적지 않는다.
