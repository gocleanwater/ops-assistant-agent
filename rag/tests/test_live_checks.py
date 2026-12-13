"""RAG 점검 테스트 (docs/planning/04-api.md 2.6). 실제 임베딩 키와 진짜 시드 파일이 있을 때만 돈다.

실행: `python -m pytest -m live -s --tb=short` (시드 처리 전에 한 번 돌리고 결과를 PR 에 적는다).
설정은 환경 변수나 rag/.env 어느 쪽에서든 읽는다. openai 인데 키가 없거나 EMBEDDING_PROVIDER 가 fake 면 건너뛰고(local 은 키 없이 돈다),
점검 대상이 있는데 경로 설정·파일·색인이 없으면 건너뛰지 않고 실패한다(점검이 조용히 통과처럼 보이면 안 된다).
미리 `python -m app.build_index` 로 색인을 만들어 두어야 한다.
출력에는 글 ID·조항 ID·점수만 넣고 본문은 넣지 않는다.
"""
from __future__ import annotations

import csv
from dataclasses import dataclass
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from app.config import API_PREFIX, INDEX_FILE, TOKEN_HEADER, Settings, get_settings
from app.embedding import create_embedder
from app.main import create_app

ISSUE_NAME = "타이틀 복귀 오류"
LIVLY_PACKAGE_ID = "jp.cocone.livly"
KO_QUERY = "GLL 들어가면 튕겨요"
POSTS_TOP_K = 8
MANUAL_QUERY = "버그 제보에 필요한 정보"
MANUAL_TOP_K = 6
# 진짜 매뉴얼(data/seed/manual/bug-report.md)의 [REQUIRED_INFO] 조항 ID. 조항 번호가 바뀌면 함께 고친다.
EXPECTED_REQUIRED_INFO_CLAUSE_IDS = [
    "bug-report#M-01",
    "bug-report#M-02",
    "bug-report#M-03",
    "bug-report#M-04",
]
FALLBACK_TOKEN = "test-token"


@dataclass(frozen=True)
class ExpectedPost:
    post_id: str
    channel: str
    lang: str


def _read_csv(path: Path) -> list[dict[str, str]]:
    with path.open(encoding="utf-8-sig", newline="") as f:
        return list(csv.DictReader(f))


def build_expected_posts(seed_plan_path: Path, post_ids_path: Path, issue_name: str) -> list[ExpectedPost]:
    """seed-plan 에서 expected 가 이슈 이름인 글을 post-ids 의 ID 로 바꾼다. post-ids 에 없는 글은 뺀다."""
    by_source_ref: dict[str, dict[str, str]] = {}
    by_post_id: dict[str, dict[str, str]] = {}
    for row in _read_csv(post_ids_path):
        by_post_id[row["post_id"]] = row
        if row["channel"] == "REVIEW":
            by_source_ref[row["source_ref"]] = row

    result: list[ExpectedPost] = []
    for row in _read_csv(seed_plan_path):
        if row.get("expected") != issue_name:
            continue
        ref, channel = row["post_ref"], row["channel"]
        if channel == "REVIEW":
            found = by_source_ref.get(ref)
        elif channel == "INQUIRY":
            found = by_post_id.get(ref)
        else:
            continue
        if found is None:
            continue
        result.append(ExpectedPost(post_id=found["post_id"], channel=channel, lang=found["lang"]))
    return sorted(result, key=lambda p: p.post_id)


def read_review_body(reviews_path: Path, source_ref: str) -> str | None:
    for row in _read_csv(reviews_path):
        if row["id"] == source_ref:
            return row["body"]
    return None


def source_ref_of(post_ids_path: Path, post_id: str) -> str | None:
    for row in _read_csv(post_ids_path):
        if row["post_id"] == post_id:
            return row["source_ref"]
    return None


# ---------------------------------------------------------------- 일반 단위 테스트 (도우미 검증)

def test_build_expected_posts_maps_ids_and_drops_missing(tmp_path):
    (tmp_path / "post-ids.csv").write_text(
        "post_id,channel,source_ref,package_id,lang\n"
        "R-00001,REVIEW,fake-1,jp.cocone.livly,ja\n"
        "R-00002,REVIEW,fake-2,jp.cocone.livly,ko\n"
        "Q-001,INQUIRY,Q-001,jp.cocone.livly,ko\n",
        encoding="utf-8",
    )
    (tmp_path / "seed-plan.csv").write_text(
        "post_ref,channel,seed_role,order,expected,note\n"
        "fake-1,REVIEW,INITIAL,1,타이틀 복귀 오류,\n"
        "fake-2,REVIEW,INITIAL,2,다른 이슈,\n"
        "Q-001,INQUIRY,INITIAL,3,타이틀 복귀 오류,\n"
        "Q-099,INQUIRY,PENDING,4,타이틀 복귀 오류,\n",
        encoding="utf-8",
    )
    posts = build_expected_posts(tmp_path / "seed-plan.csv", tmp_path / "post-ids.csv", ISSUE_NAME)
    assert posts == [ExpectedPost("Q-001", "INQUIRY", "ko"), ExpectedPost("R-00001", "REVIEW", "ja")]


def test_read_review_body_by_source_ref(tmp_path):
    path = tmp_path / "reviews.csv"
    path.write_text("id,body\nfake-1,본문 하나\nfake-2,本文二\n", encoding="utf-8")
    assert read_review_body(path, "fake-2") == "本文二"
    assert read_review_body(path, "없는-값") is None


def _live_settings(tmp_path, **over) -> Settings:
    """실제 파일이 다 있는 설정. 로컬 .env 를 읽지 않는다."""
    for name in ("post-ids.csv", "reviews.csv", "inquiries.jsonl", "seed-plan.csv"):
        (tmp_path / name).write_text("x", encoding="utf-8")
    (tmp_path / "manual").mkdir(exist_ok=True)
    (tmp_path / "index").mkdir(exist_ok=True)
    (tmp_path / "index" / INDEX_FILE).write_bytes(b"x")
    values = dict(
        openai_api_key="test-key",
        embedding_provider="openai",
        rag_post_ids_path=tmp_path / "post-ids.csv",
        rag_reviews_path=tmp_path / "reviews.csv",
        rag_inquiries_path=tmp_path / "inquiries.jsonl",
        rag_manual_dir=tmp_path / "manual",
        rag_seed_plan_path=tmp_path / "seed-plan.csv",
        rag_index_dir=tmp_path / "index",
    )
    values.update(over)
    return Settings(_env_file=None, **values)


def test_live_paths_skip_without_key_or_with_fake(tmp_path):
    for over in ({"openai_api_key": None}, {"embedding_provider": "fake"}):
        with pytest.raises(pytest.skip.Exception):
            resolve_live_paths(_live_settings(tmp_path, **over))


def test_live_paths_all_present_ok(tmp_path):
    paths = resolve_live_paths(_live_settings(tmp_path))
    assert paths.seed_plan == tmp_path / "seed-plan.csv"
    assert paths.index_dir == tmp_path / "index"


@pytest.mark.parametrize(
    "field,name",
    [
        ("rag_post_ids_path", "RAG_POST_IDS_PATH"),
        ("rag_reviews_path", "RAG_REVIEWS_PATH"),
        ("rag_inquiries_path", "RAG_INQUIRIES_PATH"),
        ("rag_manual_dir", "RAG_MANUAL_DIR"),
        ("rag_seed_plan_path", "RAG_SEED_PLAN_PATH"),
    ],
)
def test_live_paths_fail_when_key_present_but_setting_missing(tmp_path, field, name):
    with pytest.raises(pytest.fail.Exception) as missing:
        resolve_live_paths(_live_settings(tmp_path, **{field: None}))
    assert name in str(missing.value)
    with pytest.raises(pytest.fail.Exception) as absent:
        resolve_live_paths(_live_settings(tmp_path, **{field: tmp_path / "nope"}))
    assert name in str(absent.value)
    assert str(tmp_path) not in str(absent.value)


def test_live_paths_fail_when_index_missing(tmp_path):
    settings = _live_settings(tmp_path)
    (tmp_path / "index" / INDEX_FILE).unlink()
    with pytest.raises(pytest.fail.Exception) as info:
        resolve_live_paths(settings)
    assert "RAG_INDEX_DIR" in str(info.value)


# ---------------------------------------------------------------- live 점검

SECRET_BODY = "これは漏れてはいけない本物のレビュー本文です"


class _FakeResponse:
    def __init__(self, status_code: int) -> None:
        self.status_code = status_code


class _FakeClient:
    def __init__(self, status_code: int | None) -> None:
        self._status_code = status_code

    def post(self, url, json=None, headers=None):
        if self._status_code is None:
            raise RuntimeError("연결 실패")
        return _FakeResponse(self._status_code)


@pytest.mark.parametrize("status_code", [503, 500, None])
def test_search_failure_does_not_leak_body(status_code):
    hidden = _HiddenText(SECRET_BODY)
    env = LiveEnv(_FakeClient(status_code), {}, [], Path("x"), Path("y"))  # type: ignore[arg-type]
    with pytest.raises(pytest.fail.Exception) as excinfo:
        _search_posts(env, hidden, ["R-00001"])
    assert SECRET_BODY not in str(excinfo.value)
    assert SECRET_BODY not in repr(excinfo.value)
    assert SECRET_BODY not in repr(hidden)
    assert SECRET_BODY not in str(hidden)
    assert SECRET_BODY not in f"{hidden}"
    assert hidden.reveal() == SECRET_BODY
    assert str(len(SECRET_BODY)) in repr(hidden)
    if status_code is not None:
        assert str(status_code) in str(excinfo.value)


def test_load_review_text_failure_messages_have_only_ids(tmp_path):
    path = tmp_path / "reviews.csv"
    path.write_text(f"id,body\nfake-1,{SECRET_BODY}\n", encoding="utf-8")
    ok = _load_review_text(path, "fake-1", "R-00001")
    assert SECRET_BODY not in repr(ok)
    for ref in ("없는-값", None):
        with pytest.raises(pytest.fail.Exception) as excinfo:
            _load_review_text(path, ref, "R-00001")
        assert "R-00001" in str(excinfo.value)
        assert SECRET_BODY not in str(excinfo.value)


@dataclass
class LiveEnv:
    client: TestClient
    headers: dict[str, str]
    expected: list[ExpectedPost]
    post_ids_path: Path
    reviews_path: Path


@dataclass(frozen=True)
class LivePaths:
    post_ids: Path
    reviews: Path
    inquiries: Path
    manual_dir: Path
    seed_plan: Path
    index_dir: Path


def live_skip_reason(settings: Settings) -> str | None:
    """제공자별 건너뛰기 조건. fake 는 항상, openai 는 키가 없을 때만 건너뛴다. local 은 키가 필요 없다."""
    provider = settings.embedding_provider.lower()
    if provider == "fake":
        return "EMBEDDING_PROVIDER 가 fake 라 점검을 건너뜁니다"
    if provider == "openai" and not settings.openai_api_key:
        return "OPENAI_API_KEY 가 없어 점검을 건너뜁니다"
    return None


def resolve_live_paths(settings: Settings) -> LivePaths:
    """점검에 필요한 설정을 확인한다. 키가 없거나 fake 면 skip, 그 밖의 빠진 설정·파일·색인은 실패한다.

    실패 메시지에는 설정 이름만 넣는다(경로 값과 본문은 넣지 않는다).
    """
    skip_reason = live_skip_reason(settings)
    if skip_reason:
        pytest.skip(skip_reason)

    def required(name: str, value: Path | None, is_dir: bool = False) -> Path:
        if value is None:
            _fail(f"점검에 필요한 설정이 없다: {name}")
        path = Path(value)
        if not (path.is_dir() if is_dir else path.is_file()):
            _fail(f"{name} 가 가리키는 {'폴더' if is_dir else '파일'}가 없다")
        return path

    paths = LivePaths(
        post_ids=required("RAG_POST_IDS_PATH", settings.rag_post_ids_path),
        reviews=required("RAG_REVIEWS_PATH", settings.rag_reviews_path),
        inquiries=required("RAG_INQUIRIES_PATH", settings.rag_inquiries_path),
        manual_dir=required("RAG_MANUAL_DIR", settings.rag_manual_dir, is_dir=True),
        seed_plan=required("RAG_SEED_PLAN_PATH", settings.rag_seed_plan_path),
        index_dir=Path(settings.rag_index_dir),
    )
    if not (paths.index_dir / INDEX_FILE).is_file():
        _fail("RAG_INDEX_DIR 에 색인이 없다 (python -m app.build_index 를 먼저 실행)")
    return paths


@pytest.fixture
def live_env():
    settings = get_settings()
    paths = resolve_live_paths(settings)
    if not settings.rag_internal_token:
        settings = settings.model_copy(update={"rag_internal_token": FALLBACK_TOKEN})
    client = TestClient(create_app(settings, create_embedder(settings, for_query=True)))
    headers = {TOKEN_HEADER: settings.rag_internal_token}
    expected = build_expected_posts(paths.seed_plan, paths.post_ids, ISSUE_NAME)
    return LiveEnv(client, headers, expected, paths.post_ids, paths.reviews)


class _HiddenText:
    """본문을 담는 상자. repr/str 에는 글자 수만 나와서 traceback·--showlocals 에 본문이 새지 않는다."""

    __slots__ = ("_value",)

    def __init__(self, value: str) -> None:
        self._value = value

    def reveal(self) -> str:
        return self._value

    def __repr__(self) -> str:
        return f"<본문 숨김 {len(self._value)}자>"

    __str__ = __repr__


def _fail(message: str) -> None:
    """traceback(지역 변수 포함) 없이 메시지만 출력하며 실패한다. 메시지에는 ID·점수·상태 코드만 넣는다."""
    pytest.fail(message, pytrace=False)


def _load_review_text(reviews_path: Path, source_ref: str | None, query_id: str) -> _HiddenText:
    """리뷰 본문을 읽자마자 _HiddenText 에 담는다. 실패 메시지에는 글 ID 만 넣는다."""
    if not source_ref:
        _fail(f"질의로 쓸 리뷰의 source_ref 를 찾지 못했다: {query_id}")
    try:
        body = read_review_body(reviews_path, source_ref)
    except Exception as exc:  # 예외 객체·프레임에 본문이 실릴 수 있어 종류만 남긴다
        _fail(f"리뷰 본문을 읽다 실패했다: {query_id} ({type(exc).__name__})")
    if not body:
        _fail(f"질의로 쓸 리뷰 본문을 찾지 못했다: {query_id}")
    return _HiddenText(body)


def _search_posts(env: LiveEnv, text: _HiddenText, exclude: list[str]) -> list[dict]:
    try:
        response = env.client.post(
            f"{API_PREFIX}/search/posts",
            json={"text": text.reveal(), "package_id": LIVLY_PACKAGE_ID, "top_k": POSTS_TOP_K, "exclude_post_ids": exclude},
            headers=env.headers,
        )
    except Exception as exc:
        _fail(f"글 검색 요청 실패: {type(exc).__name__}")
    if response.status_code != 200:
        _fail(f"글 검색 실패: HTTP {response.status_code}")
    try:
        return response.json()["results"]
    except Exception as exc:
        _fail(f"글 검색 응답을 읽지 못했다: {type(exc).__name__}")


def _print_hits(title: str, hits: list[dict], id_key: str) -> None:
    print(f"\n[{title}]")
    for rank, hit in enumerate(hits, start=1):
        print(f"  {rank}. {hit[id_key]} score={hit['score']:.4f}")


def _assert_expected_not_empty(env: LiveEnv) -> None:
    # 진짜 표에 해당 글이 없으면 점검 자체가 성립하지 않으므로 skip 이 아니라 실패다
    if not env.expected:
        _fail(f"seed-plan 에 expected='{ISSUE_NAME}' 이고 post-ids 에 있는 글이 없다")


@pytest.mark.live
def test_ko_query_finds_japanese_review(live_env):
    _assert_expected_not_empty(live_env)
    targets = {p.post_id for p in live_env.expected if p.channel == "REVIEW" and p.lang == "ja"}
    hits = _search_posts(live_env, _HiddenText(KO_QUERY), [])
    _print_hits("한→일", hits, "post_id")
    found = sorted(targets & {h["post_id"] for h in hits})
    if not found:
        _fail(f"상위 {POSTS_TOP_K}건에 기대한 일본어 리뷰가 없다. 기대 후보 ID: {sorted(targets)}")


@pytest.mark.live
def test_japanese_review_finds_korean_inquiry(live_env):
    _assert_expected_not_empty(live_env)
    ja_reviews = sorted(p.post_id for p in live_env.expected if p.channel == "REVIEW" and p.lang == "ja")
    if not ja_reviews:
        _fail(f"기대 집합에 일본어 리뷰가 없어 질의로 쓸 글이 없다 (이슈: {ISSUE_NAME})")
    query_id = ja_reviews[0]
    # 본문은 읽는 즉시 _HiddenText 에 담고, str 본문을 지역 변수로 남기지 않는다
    hidden_query = _load_review_text(
        live_env.reviews_path, source_ref_of(live_env.post_ids_path, query_id), query_id
    )
    targets = {p.post_id for p in live_env.expected if p.channel == "INQUIRY" and p.lang == "ko"}

    hits = _search_posts(live_env, hidden_query, [query_id])
    print(f"\n질의 글 ID: {query_id}")
    _print_hits("일→한", hits, "post_id")
    found = sorted(targets & {h["post_id"] for h in hits})
    if not found:
        _fail(f"상위 {POSTS_TOP_K}건에 기대한 한국어 문의가 없다. 기대 후보 ID: {sorted(targets)}")


@pytest.mark.live
def test_manual_search_contains_required_info_clauses(live_env):
    response = live_env.client.post(
        f"{API_PREFIX}/search/manual",
        json={"query": MANUAL_QUERY, "top_k": MANUAL_TOP_K},
        headers=live_env.headers,
    )
    if response.status_code != 200:
        _fail(f"매뉴얼 검색 실패: HTTP {response.status_code}")
    hits = response.json()["results"]
    _print_hits("매뉴얼", hits, "clause_id")
    missing = sorted(set(EXPECTED_REQUIRED_INFO_CLAUSE_IDS) - {h["clause_id"] for h in hits})
    if missing:
        _fail(f"상위 {MANUAL_TOP_K}건에 빠진 기대 조항 ID: {missing}")
