import json
import re

import numpy as np
import pytest

from app.config import INDEX_META_FILE, INDEX_VECTORS_FILE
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
    assert sorted(p.name for p in (tmp_path / "idx").iterdir()) == sorted(
        [INDEX_META_FILE, INDEX_VECTORS_FILE]
    )


def test_폴더_없으면_None(tmp_path):
    assert VectorIndex.load(tmp_path / "none") is None


def test_개수_불일치는_오류(tmp_path):
    make_index().save(tmp_path)
    meta_path = tmp_path / INDEX_META_FILE
    meta = json.loads(meta_path.read_text(encoding="utf-8"))
    meta["post_ids"].append("extra")
    meta["post_package_ids"].append("A")
    meta_path.write_text(json.dumps(meta), encoding="utf-8")
    with pytest.raises(ValueError):
        VectorIndex.load(tmp_path)


def test_build_index와_본문_미저장(tmp_path):
    posts = [PostDoc("p1", "A", "비밀본문ZZZ 하나"), PostDoc("p2", "A", "둘")]
    clauses = [ClauseDoc("c1", "조항본문YYY")]
    idx = build_index(posts, clauses, FakeEmbedder())
    assert re.fullmatch(r"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z", idx.built_at)
    assert idx.post_vectors.shape[0] == 2 and idx.clause_vectors.shape[0] == 1
    idx.save(tmp_path)
    for f in tmp_path.iterdir():
        raw = f.read_bytes()
        assert "비밀본문".encode() not in raw and "조항본문".encode() not in raw
    meta = json.loads((tmp_path / INDEX_META_FILE).read_text(encoding="utf-8"))
    assert meta["post_count"] == 2 and meta["clause_count"] == 1


def test_빈_입력도_색인됨():
    idx = build_index([], [], FakeEmbedder(), built_at="2026-12-10T02:00:00Z")
    assert idx.post_vectors.shape[0] == 0 and idx.clause_vectors.shape[0] == 0
    assert idx.built_at == "2026-12-10T02:00:00Z"


def test_id_중복은_오류():
    with pytest.raises(ValueError):
        build_index([PostDoc("p", "A", "x"), PostDoc("p", "A", "y")], [], FakeEmbedder())
    with pytest.raises(ValueError):
        build_index([], [ClauseDoc("c", "x"), ClauseDoc("c", "y")], FakeEmbedder())
