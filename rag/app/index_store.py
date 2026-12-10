"""벡터 색인(글·조항)의 만들기, 검색, 저장, 읽기."""
from __future__ import annotations

import json
import os
from collections.abc import Collection
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path

import numpy as np

from app.config import INDEX_META_FILE, INDEX_VECTORS_FILE
from app.embedding import Embedder
from app.sources import ClauseDoc, PostDoc

BUILT_AT_FORMAT = "%Y-%m-%dT%H:%M:%SZ"


def _top_k(ids: list[str], scores: np.ndarray, top_k: int) -> list[tuple[str, float]]:
    """점수 내림차순, 동점은 id 오름차순으로 top_k 건."""
    ranked = sorted(zip(ids, scores.tolist()), key=lambda pair: (-pair[1], pair[0]))
    return [(i, min(max(float(s), 0.0), 1.0)) for i, s in ranked[:top_k]]


@dataclass
class VectorIndex:
    post_ids: list[str]
    post_package_ids: list[str]
    post_vectors: np.ndarray
    clause_ids: list[str]
    clause_vectors: np.ndarray
    embedding_model: str
    built_at: str

    def _check_query(self, query_vector: np.ndarray, vectors: np.ndarray) -> np.ndarray:
        query = np.asarray(query_vector, dtype=np.float32)
        if query.ndim != 1 or query.shape[0] != vectors.shape[1]:
            raise ValueError("질의 벡터 차원이 색인과 다릅니다")
        return query

    def search_posts(
        self,
        query_vector: np.ndarray,
        package_id: str,
        top_k: int,
        exclude_post_ids: Collection[str] = (),
    ) -> list[tuple[str, float]]:
        query = self._check_query(query_vector, self.post_vectors)
        excluded = set(exclude_post_ids)
        rows = [
            i
            for i, (pid, pkg) in enumerate(zip(self.post_ids, self.post_package_ids))
            if pkg == package_id and pid not in excluded
        ]
        if not rows:
            return []
        scores = self.post_vectors[rows] @ query
        return _top_k([self.post_ids[i] for i in rows], scores, top_k)

    def search_clauses(self, query_vector: np.ndarray, top_k: int) -> list[tuple[str, float]]:
        query = self._check_query(query_vector, self.clause_vectors)
        if not self.clause_ids:
            return []
        return _top_k(self.clause_ids, self.clause_vectors @ query, top_k)

    def save(self, index_dir: Path) -> None:
        index_dir = Path(index_dir)
        index_dir.mkdir(parents=True, exist_ok=True)
        vectors_path = index_dir / INDEX_VECTORS_FILE
        meta_path = index_dir / INDEX_META_FILE
        # np.savez 는 이름 끝에 .npz 를 붙이므로 임시 파일도 .npz 로 끝낸다
        tmp_vectors = index_dir / f"tmp-{os.getpid()}-{INDEX_VECTORS_FILE}"
        tmp_meta = index_dir / f"tmp-{os.getpid()}-{INDEX_META_FILE}"
        np.savez(tmp_vectors, post_vectors=self.post_vectors, clause_vectors=self.clause_vectors)
        meta = {
            "post_ids": self.post_ids,
            "post_package_ids": self.post_package_ids,
            "clause_ids": self.clause_ids,
            "embedding_model": self.embedding_model,
            "built_at": self.built_at,
            "post_count": len(self.post_ids),
            "clause_count": len(self.clause_ids),
        }
        tmp_meta.write_text(json.dumps(meta, ensure_ascii=False), encoding="utf-8")
        os.replace(tmp_vectors, vectors_path)
        os.replace(tmp_meta, meta_path)  # meta 를 마지막에 바꿔 반쯤 쓰인 색인을 막는다

    @classmethod
    def load(cls, index_dir: Path) -> "VectorIndex | None":
        index_dir = Path(index_dir)
        meta_path = index_dir / INDEX_META_FILE
        vectors_path = index_dir / INDEX_VECTORS_FILE
        if not meta_path.is_file() or not vectors_path.is_file():
            return None
        meta = json.loads(meta_path.read_text(encoding="utf-8"))
        with np.load(vectors_path, allow_pickle=False) as data:
            post_vectors = data["post_vectors"]
            clause_vectors = data["clause_vectors"]
        if not (
            len(meta["post_ids"]) == len(meta["post_package_ids"]) == post_vectors.shape[0]
            and len(meta["clause_ids"]) == clause_vectors.shape[0]
        ):
            raise ValueError("색인 파일의 개수가 서로 맞지 않습니다")
        return cls(
            post_ids=list(meta["post_ids"]),
            post_package_ids=list(meta["post_package_ids"]),
            post_vectors=post_vectors,
            clause_ids=list(meta["clause_ids"]),
            clause_vectors=clause_vectors,
            embedding_model=meta["embedding_model"],
            built_at=meta["built_at"],
        )


def _check_unique(ids: list[str], label: str) -> None:
    if len(set(ids)) != len(ids):
        raise ValueError(f"중복된 {label} 가 있습니다")


def build_index(
    post_docs: list[PostDoc],
    clause_docs: list[ClauseDoc],
    embedder: Embedder,
    built_at: str | None = None,
) -> VectorIndex:
    post_ids = [d.post_id for d in post_docs]
    clause_ids = [d.clause_id for d in clause_docs]
    _check_unique(post_ids, "post_id")
    _check_unique(clause_ids, "clause_id")
    post_vectors = embedder.embed([d.text for d in post_docs])
    clause_vectors = embedder.embed([d.text for d in clause_docs])
    if built_at is None:
        built_at = datetime.now(timezone.utc).strftime(BUILT_AT_FORMAT)
    return VectorIndex(
        post_ids=post_ids,
        post_package_ids=[d.package_id for d in post_docs],
        post_vectors=post_vectors,
        clause_ids=clause_ids,
        clause_vectors=clause_vectors,
        embedding_model=embedder.model_name,
        built_at=built_at,
    )
