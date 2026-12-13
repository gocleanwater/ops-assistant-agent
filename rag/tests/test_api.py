import csv
import json
import logging

import pytest
from fastapi.testclient import TestClient

from app.config import FAKE_EMBEDDING_MODEL, INDEX_FILE, Settings
from app.embedding import EmbeddingError, FakeEmbedder
from app.index_store import build_index
from app.main import create_app

TOKEN = "test-token"
H = {"X-Internal-Token": TOKEN}
POSTS = "/rag/v1/search/posts"
MANUAL = "/rag/v1/search/manual"
HEALTH = "/rag/v1/health"
LIVLY = "jp.cocone.livly"
BUILT_AT = "2026-12-10T02:00:00Z"


def make_settings(index_dir, token=TOKEN):
    return Settings(_env_file=None, rag_internal_token=token, rag_index_dir=index_dir, embedding_provider="fake")


def save_index(index_dir, post_docs, clause_docs, embedder=None, model_name=None):
    index = build_index(post_docs, clause_docs, embedder or FakeEmbedder(), built_at=BUILT_AT)
    if model_name:
        index.embedding_model = model_name
    index.save(index_dir)


@pytest.fixture
def index_dir(tmp_path):
    return tmp_path / "index"


@pytest.fixture
def client(index_dir, sample_post_docs, sample_clause_docs):
    save_index(index_dir, sample_post_docs, sample_clause_docs)
    app = create_app(make_settings(index_dir), FakeEmbedder())
    return TestClient(app)


@pytest.fixture
def empty_client(index_dir):
    app = create_app(make_settings(index_dir), FakeEmbedder())
    return TestClient(app)


def post_search(c, **over):
    body = {"text": "튕겨요", "package_id": LIVLY, "top_k": 5}
    body.update(over)
    return c.post(POSTS, json=body, headers=H)


# ---------- search/posts ----------

def test_package_filter(client, sample_post_docs):
    ids = {d.post_id for d in sample_post_docs if d.package_id == LIVLY}
    results = post_search(client, top_k=50).json()["results"]
    assert {r["post_id"] for r in results} == ids


def test_exclude_post_ids(client):
    first = post_search(client, top_k=50).json()["results"][0]["post_id"]
    results = post_search(client, top_k=50, exclude_post_ids=[first]).json()["results"]
    assert first not in [r["post_id"] for r in results]


def test_top_k_cuts(client):
    assert len(post_search(client, top_k=2).json()["results"]) == 2


def test_unknown_package_empty_200(client):
    resp = post_search(client, package_id="no.such.app")
    assert resp.status_code == 200
    assert resp.json() == {"results": []}


def test_response_keys_scores_sorted(client):
    results = post_search(client, top_k=50).json()["results"]
    assert results
    for r in results:
        assert set(r) == {"post_id", "score"}
        assert 0.0 <= r["score"] <= 1.0
    scores = [r["score"] for r in results]
    assert scores == sorted(scores, reverse=True)


def test_same_text_ranks_first(client, sample_post_docs):
    for doc in [d for d in sample_post_docs if d.package_id == LIVLY]:
        results = post_search(client, text=doc.text, top_k=3).json()["results"]
        assert results[0]["post_id"] == doc.post_id


def test_unindexed_posts_never_returned(client, fixtures_dir):
    with (fixtures_dir / "post-ids.csv").open(encoding="utf-8-sig", newline="") as f:
        allowed = {row["post_id"] for row in csv.DictReader(f)}
    with (fixtures_dir / "reviews.csv").open(encoding="utf-8-sig", newline="") as f:
        unlisted_review = next(r["body"] for r in csv.DictReader(f) if r["id"] == "fake-gp-009")
    with (fixtures_dir / "inquiries.jsonl").open(encoding="utf-8") as f:
        pending_inquiry = next(
            d["body"] for d in map(json.loads, filter(str.strip, f)) if d["id"] == "Q-006"
        )
    # 색인에 없는 글의 본문을 그대로 질의로 넣어도, 자기 자신이 나오지 않고 점수도 1.0 에 못 미친다
    for pkg in (LIVLY, "jp.cocone.sweetdays"):
        for text in (unlisted_review, pending_inquiry):
            results = post_search(client, text=text, package_id=pkg, top_k=50).json()["results"]
            ids = {r["post_id"] for r in results}
            assert ids <= allowed
            assert "Q-006" not in ids
            if results:
                assert results[0]["score"] < 1.0


# ---------- search/manual ----------

def test_manual_search(client, sample_clause_docs):
    resp = client.post(MANUAL, json={"query": "버그 제보에 필요한 정보", "top_k": 3}, headers=H)
    assert resp.status_code == 200
    results = resp.json()["results"]
    assert len(results) == 3
    known = {d.clause_id for d in sample_clause_docs}
    for r in results:
        assert set(r) == {"clause_id", "score"}
        assert r["clause_id"] in known
        assert r["clause_id"].startswith("bug-report#M-")


def test_manual_top_k_larger_than_count(client, sample_clause_docs):
    resp = client.post(MANUAL, json={"query": "정보", "top_k": 50}, headers=H)
    assert len(resp.json()["results"]) == len(sample_clause_docs)


# ---------- health ----------

def test_health(client, fixtures_dir, sample_clause_docs):
    resp = client.get(HEALTH, headers=H)
    assert resp.status_code == 200
    body = resp.json()
    assert set(body) == {"status", "post_count", "clause_count", "embedding_model", "index_built_at", "fingerprint"}
    rows = (fixtures_dir / "post-ids.csv").read_text(encoding="utf-8").strip().splitlines()[1:]
    assert body["status"] == "ok"
    assert body["post_count"] == len(rows)
    assert body["clause_count"] == len(sample_clause_docs)
    assert body["embedding_model"] == FAKE_EMBEDDING_MODEL
    assert body["index_built_at"] == BUILT_AT
    assert isinstance(body["fingerprint"], str) and len(body["fingerprint"]) == 64


# ---------- 인증 ----------

@pytest.mark.parametrize("headers", [{}, {"X-Internal-Token": "wrong"}, {"X-Internal-Token": ""}])
def test_unauthorized_all_paths(client, headers):
    calls = [
        client.post(POSTS, json={"text": "a", "package_id": LIVLY, "top_k": 1}, headers=headers),
        client.post(MANUAL, json={"query": "a", "top_k": 1}, headers=headers),
        client.get(HEALTH, headers=headers),
    ]
    for resp in calls:
        assert resp.status_code == 401
        assert resp.json() == {"detail": "unauthorized"}


def test_missing_token_setting_raises(index_dir):
    with pytest.raises(RuntimeError):
        create_app(make_settings(index_dir, token=None), FakeEmbedder())
    with pytest.raises(RuntimeError):
        create_app(make_settings(index_dir, token=""), FakeEmbedder())


# ---------- 400 ----------

@pytest.mark.parametrize(
    "over",
    [
        {"text": ""},
        {"text": "가" * 4001},
        {"top_k": 0},
        {"top_k": 51},
        {"top_k": "3"},
        {"text": None},
    ],
)
def test_posts_bad_body_400(client, over):
    resp = post_search(client, **over)
    assert resp.status_code == 400
    assert isinstance(resp.json()["detail"], str)


@pytest.mark.parametrize("missing", ["text", "top_k", "package_id"])
def test_posts_missing_field_400(client, missing):
    body = {"text": "a", "package_id": LIVLY, "top_k": 5}
    del body[missing]
    resp = client.post(POSTS, json=body, headers=H)
    assert resp.status_code == 400
    assert isinstance(resp.json()["detail"], str)
    assert missing in resp.json()["detail"]


def test_broken_json_detail_is_fixed_sentence(client):
    for path in (POSTS, MANUAL):
        resp = client.post(path, content=b'{"text": ', headers={**H, "Content-Type": "application/json"})
        assert resp.status_code == 400
        assert resp.json() == {"detail": "본문: JSON 형식이 올바르지 않습니다"}


@pytest.mark.parametrize("raw", [b"not json", b"", b"[1, 2]"])
def test_not_json_400(client, raw):
    for path in (POSTS, MANUAL):
        resp = client.post(path, content=raw, headers={**H, "Content-Type": "application/json"})
        assert resp.status_code == 400
        assert isinstance(resp.json()["detail"], str)


@pytest.mark.parametrize("body", [{"query": "", "top_k": 1}, {"query": "a"}, {"query": "a", "top_k": 51}])
def test_manual_bad_body_400(client, body):
    resp = client.post(MANUAL, json=body, headers=H)
    assert resp.status_code == 400
    assert isinstance(resp.json()["detail"], str)


def test_400_detail_has_no_request_text(client):
    secret = "비밀스러운질의문장" * 600  # 4000자 초과
    resp = post_search(client, text=secret)
    assert resp.status_code == 400
    assert "비밀스러운" not in resp.json()["detail"]
    resp = post_search(client, text="비밀스러운질의문장", top_k="비밀스러운질의문장")
    assert resp.status_code == 400
    assert "비밀스러운" not in resp.json()["detail"]


# ---------- 503 ----------

def test_index_not_ready_all_paths(empty_client):
    calls = [
        empty_client.post(POSTS, json={"text": "a", "package_id": LIVLY, "top_k": 1}, headers=H),
        empty_client.post(MANUAL, json={"query": "a", "top_k": 1}, headers=H),
        empty_client.get(HEALTH, headers=H),
    ]
    for resp in calls:
        assert resp.status_code == 503
        assert resp.json() == {"detail": "index not ready"}


def test_check_order(empty_client):
    # 틀린 토큰 + 틀린 본문 -> 401
    resp = empty_client.post(POSTS, json={"top_k": 0}, headers={"X-Internal-Token": "bad"})
    assert resp.status_code == 401
    assert resp.json() == {"detail": "unauthorized"}
    resp = empty_client.post(POSTS, content=b"x", headers={"X-Internal-Token": "bad"})
    assert resp.status_code == 401
    # 맞는 토큰 + 틀린 본문 + 색인 없음 -> 400
    resp = empty_client.post(POSTS, json={"top_k": 0}, headers=H)
    assert resp.status_code == 400
    resp = empty_client.post(MANUAL, json={"top_k": 0}, headers=H)
    assert resp.status_code == 400
    # 맞는 토큰 + 맞는 본문 + 색인 없음 -> 503
    resp = post_search(empty_client)
    assert resp.status_code == 503


def test_trailing_slash_is_404_without_redirect(client):
    for path in (HEALTH + "/", POSTS + "/", MANUAL + "/"):
        resp = client.get(path, follow_redirects=False)
        assert resp.status_code == 404
        resp = client.post(path, json={}, headers=H, follow_redirects=False)
        assert resp.status_code == 404


def test_exclude_post_ids_null_is_accepted(client):
    resp = post_search(client, exclude_post_ids=None)
    assert resp.status_code == 200
    assert resp.json() == post_search(client).json()
    assert post_search(client, exclude_post_ids=[1]).status_code == 400


def test_empty_index_returns_empty_results_not_500(index_dir):
    save_index(index_dir, [], [], embedder=FakeEmbedder())
    c = TestClient(create_app(make_settings(index_dir), FakeEmbedder()), raise_server_exceptions=False)
    assert post_search(c).json() == {"results": []}
    assert c.post(MANUAL, json={"query": "a", "top_k": 3}, headers=H).json() == {"results": []}


def test_index_built_after_start(empty_client, index_dir, sample_post_docs, sample_clause_docs):
    assert post_search(empty_client).status_code == 503
    save_index(index_dir, sample_post_docs, sample_clause_docs)
    assert post_search(empty_client).status_code == 200
    assert empty_client.get(HEALTH, headers=H).json()["post_count"] == len(sample_post_docs)


def test_index_rebuilt_is_reloaded(client, index_dir, sample_post_docs, sample_clause_docs):
    assert client.get(HEALTH, headers=H).json()["post_count"] == len(sample_post_docs)
    save_index(index_dir, sample_post_docs[:3], sample_clause_docs)
    assert client.get(HEALTH, headers=H).json()["post_count"] == 3


def test_reindex_while_running_is_picked_up_without_stray_files(
    client, index_dir, sample_post_docs, sample_clause_docs
):
    assert client.get(HEALTH, headers=H).json()["post_count"] == len(sample_post_docs)
    save_index(index_dir, sample_post_docs[:2], sample_clause_docs)
    assert client.get(HEALTH, headers=H).json()["post_count"] == 2
    assert [p.name for p in index_dir.iterdir()] == [INDEX_FILE]


def test_read_failure_is_retried_next_request_and_warned_once(
    index_dir, sample_post_docs, sample_clause_docs, monkeypatch, caplog
):
    from app.index_store import VectorIndex

    save_index(index_dir, sample_post_docs, sample_clause_docs)
    real_load = VectorIndex.load.__func__
    failures = []

    def flaky(cls, directory):
        if len(failures) < 2:
            failures.append(1)
            raise PermissionError("사용 중")
        return real_load(cls, directory)

    monkeypatch.setattr(VectorIndex, "load", classmethod(flaky))
    c = TestClient(create_app(make_settings(index_dir), FakeEmbedder()))
    with caplog.at_level(logging.WARNING, logger="rag"):
        assert post_search(c).status_code == 503
        assert post_search(c).status_code == 503
        assert post_search(c).status_code == 200  # 같은 파일 상태에서 다시 시도해 읽는다
    assert len([r for r in caplog.records if "읽지 못했습니다" in r.getMessage()]) == 1


def test_transient_permission_error_keeps_old_index(
    client, index_dir, sample_post_docs, sample_clause_docs, monkeypatch
):
    from app.index_store import VectorIndex

    assert client.get(HEALTH, headers=H).json()["post_count"] == len(sample_post_docs)
    save_index(index_dir, sample_post_docs[:3], sample_clause_docs)
    real_load = VectorIndex.load.__func__
    calls = []

    def locked_once(cls, directory):
        if not calls:
            calls.append(1)
            raise PermissionError("사용 중")
        return real_load(cls, directory)

    monkeypatch.setattr(VectorIndex, "load", classmethod(locked_once))
    resp = client.get(HEALTH, headers=H)
    assert resp.status_code == 200  # 잠금 중에는 옛 색인으로 답한다
    assert resp.json()["post_count"] == len(sample_post_docs)
    assert client.get(HEALTH, headers=H).json()["post_count"] == 3  # 다음 요청에서 새 색인


def test_embedding_model_mismatch_503(index_dir, sample_post_docs, sample_clause_docs, caplog):
    save_index(index_dir, sample_post_docs, sample_clause_docs, model_name="other-model")
    c = TestClient(create_app(make_settings(index_dir), FakeEmbedder()))
    with caplog.at_level(logging.WARNING, logger="rag"):
        for _ in range(2):
            assert post_search(c).status_code == 503
            assert c.get(HEALTH, headers=H).status_code == 503
    assert len([r for r in caplog.records if "달라" in r.getMessage()]) == 1


def test_broken_index_503(index_dir, sample_post_docs, sample_clause_docs):
    save_index(index_dir, sample_post_docs, sample_clause_docs)
    (index_dir / INDEX_FILE).write_bytes(b"garbage")
    c = TestClient(create_app(make_settings(index_dir), FakeEmbedder()))
    assert post_search(c).status_code == 503


# ---------- 임베딩 실패, 500, 기타 ----------

class FailingEmbedder(FakeEmbedder):
    def embed(self, texts):
        raise EmbeddingError("fail")


class CrashingEmbedder(FakeEmbedder):
    def embed(self, texts):
        raise KeyError("boom")


def test_embedding_failure_503(index_dir, sample_post_docs, sample_clause_docs, caplog):
    save_index(index_dir, sample_post_docs, sample_clause_docs)
    c = TestClient(create_app(make_settings(index_dir), FailingEmbedder()))
    with caplog.at_level(logging.WARNING, logger="rag"):
        resp = post_search(c, text="질의본문절대로그에없어야함")
    assert resp.status_code == 503
    assert resp.json() == {"detail": "embedding failed"}
    assert "질의본문" not in caplog.text


def test_unhandled_500(index_dir, sample_post_docs, sample_clause_docs):
    save_index(index_dir, sample_post_docs, sample_clause_docs)
    c = TestClient(create_app(make_settings(index_dir), CrashingEmbedder()), raise_server_exceptions=False)
    resp = post_search(c)
    assert resp.status_code == 500
    assert resp.json() == {"detail": "internal error"}


def test_docs_disabled_and_default_codes(client):
    for path in ("/docs", "/redoc", "/openapi.json", "/nope"):
        assert client.get(path).status_code == 404
    assert client.get(POSTS, headers=H).status_code == 405


def test_module_import_without_env_is_safe():
    import importlib

    import app.main as main

    importlib.reload(main)  # import 만으로는 앱을 만들지 않는다
    assert main._app is None
