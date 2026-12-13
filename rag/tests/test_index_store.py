import os
import re

import numpy as np
import pytest

import app.index_store as index_store
from app.config import INDEX_FILE
from app.embedding import FakeEmbedder
from app.index_store import VectorIndex, build_index
from app.sources import ClauseDoc, PostDoc


def make_index():
    vectors = np.array(
        [[1, 0], [0.8, 0.6], [0, 1], [-1, 0], [1, 0]], dtype=np.float32
    )
    return VectorIndex(
        post_ids=["p1", "p2", "p3", "p4", "p0"],
        post_package_ids=["A", "A", "A", "A", "B"],
        post_vectors=vectors,
        clause_ids=["c2", "c1"],
        clause_vectors=np.array([[1, 0], [1, 0]], dtype=np.float32),
        embedding_model="test@2",
        built_at="2026-12-10T02:00:00Z",
    )


Q = np.array([1, 0], dtype=np.float32)


def test_package_거르기와_내림차순_점수범위():
    res = make_index().search_posts(Q, "A", 10)
    assert [i for i, _ in res] == ["p1", "p2", "p3", "p4"]
    scores = [s for _, s in res]
    assert scores == sorted(scores, reverse=True)
    assert all(0.0 <= s <= 1.0 and type(s) is float for s in scores)


def test_음수_코사인은_0으로_자름():
    res = dict(make_index().search_posts(Q, "A", 10))
    assert res["p4"] == 0.0


def test_exclude_top_k():
    idx = make_index()
    res = idx.search_posts(Q, "A", 1, exclude_post_ids=["p1"])
    assert [i for i, _ in res] == ["p2"]
    assert len(idx.search_posts(Q, "A", 2)) == 2


def test_맞는_글이_없으면_빈_목록():
    idx = make_index()
    assert idx.search_posts(Q, "ZZZ", 5) == []
    assert idx.search_posts(Q, "B", 5, exclude_post_ids=["p0"]) == []


def test_동점은_id_오름차순():
    idx = make_index()
    assert [i for i, _ in idx.search_clauses(Q, 5)] == ["c1", "c2"]
    idx.post_vectors[1] = [1, 0]
    assert [i for i, _ in idx.search_posts(Q, "A", 2)] == ["p1", "p2"]


def test_차원_불일치는_오류():
    with pytest.raises(ValueError):
        make_index().search_posts(np.zeros(3, dtype=np.float32), "A", 1)
    with pytest.raises(ValueError):
        make_index().search_clauses(np.zeros(3, dtype=np.float32), 1)


def test_저장_읽기_왕복(tmp_path):
    idx = make_index()
    idx.save(tmp_path / "idx")
    loaded = VectorIndex.load(tmp_path / "idx")
    assert loaded.post_ids == idx.post_ids
    assert loaded.post_package_ids == idx.post_package_ids
    assert loaded.clause_ids == idx.clause_ids
    assert loaded.embedding_model == "test@2" and loaded.built_at == idx.built_at
    assert np.array_equal(loaded.post_vectors, idx.post_vectors)
    assert np.array_equal(loaded.clause_vectors, idx.clause_vectors)
    assert [p.name for p in (tmp_path / "idx").iterdir()] == [INDEX_FILE]  # 임시 파일이 남지 않는다


def test_폴더_없으면_None(tmp_path):
    assert VectorIndex.load(tmp_path / "none") is None


def test_개수_불일치는_오류(tmp_path):
    idx = make_index()
    idx.post_ids.append("extra")  # 메타의 글 개수만 벡터 행 수보다 많게 만든다
    idx.post_package_ids.append("A")
    idx.save(tmp_path)
    with pytest.raises(ValueError):
        VectorIndex.load(tmp_path)


def test_build_index와_본문_미저장(tmp_path):
    posts = [PostDoc("p1", "A", "비밀본문ZZZ 하나"), PostDoc("p2", "A", "둘")]
    clauses = [ClauseDoc("c1", "조항본문YYY")]
    idx = build_index(posts, clauses, FakeEmbedder())
    assert re.fullmatch(r"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z", idx.built_at)
    assert idx.post_vectors.shape[0] == 2 and idx.clause_vectors.shape[0] == 1
    idx.save(tmp_path)
    assert [f.name for f in tmp_path.iterdir()] == [INDEX_FILE]
    raw = (tmp_path / INDEX_FILE).read_bytes()
    assert "비밀본문".encode() not in raw and "조항본문".encode() not in raw
    loaded = VectorIndex.load(tmp_path)
    assert loaded.post_ids == ["p1", "p2"] and loaded.clause_ids == ["c1"]


def test_빈_입력도_색인됨():
    idx = build_index([], [], FakeEmbedder(), built_at="2026-12-10T02:00:00Z")
    assert idx.post_vectors.shape[0] == 0 and idx.clause_vectors.shape[0] == 0
    assert idx.built_at == "2026-12-10T02:00:00Z"


def test_id_중복은_오류():
    with pytest.raises(ValueError):
        build_index([PostDoc("p", "A", "x"), PostDoc("p", "A", "y")], [], FakeEmbedder())
    with pytest.raises(ValueError):
        build_index([], [ClauseDoc("c", "x"), ClauseDoc("c", "y")], FakeEmbedder())


def _fail_replace(monkeypatch, times):
    """os.replace 가 처음 times 번 PermissionError 를 내게 한다. 호출 횟수를 담은 리스트를 돌려준다."""
    real = os.replace
    calls = []

    def fake(src, dst):
        calls.append(1)
        if len(calls) <= times:
            raise PermissionError("사용 중")
        return real(src, dst)

    monkeypatch.setattr(os, "replace", fake)
    monkeypatch.setattr(index_store, "INDEX_REPLACE_BACKOFF_SECONDS", 0)
    return calls


def test_저장은_PermissionError면_다시_시도해_성공(tmp_path, monkeypatch):
    calls = _fail_replace(monkeypatch, 2)
    make_index().save(tmp_path)
    assert len(calls) == 3
    assert [f.name for f in tmp_path.iterdir()] == [INDEX_FILE]
    assert VectorIndex.load(tmp_path).post_ids == make_index().post_ids


def test_끝까지_실패하면_예외_임시파일없음_옛_색인_유지(tmp_path, monkeypatch):
    old = make_index()
    old.save(tmp_path)
    _fail_replace(monkeypatch, 10_000)
    new = make_index()
    new.post_ids = ["n1", "n2", "n3", "n4", "n0"]
    with pytest.raises(PermissionError):
        new.save(tmp_path)
    assert [f.name for f in tmp_path.iterdir()] == [INDEX_FILE]
    assert VectorIndex.load(tmp_path).post_ids == old.post_ids


def test_글_0건이면_차원이_달라도_빈_목록():
    idx = VectorIndex(
        post_ids=[],
        post_package_ids=[],
        post_vectors=np.zeros((0, 0), dtype=np.float32),
        clause_ids=[],
        clause_vectors=np.zeros((0, 0), dtype=np.float32),
        embedding_model="test@2",
        built_at="2026-12-10T02:00:00Z",
    )
    assert idx.search_posts(Q, "A", 5) == []
    assert idx.search_clauses(Q, 5) == []


def test_fingerprint_순서와_내용에_민감하고_저장됨(tmp_path):
    from app.index_store import compute_fingerprint

    a = compute_fingerprint(["p1", "p2"], ["c1"])
    assert a == compute_fingerprint(["p1", "p2"], ["c1"])
    assert a != compute_fingerprint(["p2", "p1"], ["c1"])
    assert a != compute_fingerprint(["p1", "p2"], ["c2"])
    assert a != compute_fingerprint(["p1"], ["p2", "c1"])
    idx = make_index()
    idx.fingerprint = compute_fingerprint(idx.post_ids, idx.clause_ids)
    idx.save(tmp_path)
    assert VectorIndex.load(tmp_path).fingerprint == idx.fingerprint


def test_fingerprint_없는_옛_색인도_읽힘(tmp_path):
    make_index().save(tmp_path)  # fingerprint 기본값 None
    assert VectorIndex.load(tmp_path).fingerprint is None
    # 메타에 키 자체가 없는 옛 파일
    import json

    path = tmp_path / INDEX_FILE
    with np.load(path, allow_pickle=False) as data:
        arrays = {k: np.array(data[k]) for k in ("post_vectors", "clause_vectors")}
        meta = json.loads(str(data["meta"][()]))
    meta.pop("fingerprint")
    with path.open("wb") as f:
        np.savez(f, meta=np.array(json.dumps(meta)), **arrays)
    assert VectorIndex.load(tmp_path).fingerprint is None


def test_build_index가_fingerprint를_채움(sample_post_docs, sample_clause_docs):
    from app.embedding import FakeEmbedder
    from app.index_store import compute_fingerprint

    idx = build_index(sample_post_docs, sample_clause_docs, FakeEmbedder())
    assert idx.fingerprint == compute_fingerprint(idx.post_ids, idx.clause_ids)
