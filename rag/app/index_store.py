"""벡터 색인(글·조항)의 만들기, 검색, 저장, 읽기."""
from __future__ import annotations

import hashlib
import json
import os
import time
import uuid
from collections.abc import Collection
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path

import numpy as np

from app.config import INDEX_FILE, INDEX_REPLACE_BACKOFF_SECONDS, INDEX_REPLACE_RETRIES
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
    fingerprint: str | None = None  # 옛 색인 파일에는 없다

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
        if not self.post_ids:  # 글이 0건이면 차원 검사보다 먼저 빈 목록
            return []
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
        if not self.clause_ids:
            return []
        query = self._check_query(query_vector, self.clause_vectors)
        return _top_k(self.clause_ids, self.clause_vectors @ query, top_k)

    def save(self, index_dir: Path) -> None:
        """벡터 둘과 메타를 임시 npz 하나에 쓰고 os.replace 한 번으로 바꾼다."""
        index_dir = Path(index_dir)
        index_dir.mkdir(parents=True, exist_ok=True)
        target = index_dir / INDEX_FILE
        tmp = index_dir / f"tmp-{os.getpid()}-{uuid.uuid4().hex}.npz"
        meta = {
            "post_ids": self.post_ids,
            "post_package_ids": self.post_package_ids,
            "clause_ids": self.clause_ids,
            "embedding_model": self.embedding_model,
            "built_at": self.built_at,
            "fingerprint": self.fingerprint,
            "post_count": len(self.post_ids),
            "clause_count": len(self.clause_ids),
        }
        try:
            with tmp.open("wb") as f:  # 파일 객체를 넘기면 np.savez 가 이름 끝에 .npz 를 붙이지 않는다
                np.savez(
                    f,
                    post_vectors=self.post_vectors,
                    clause_vectors=self.clause_vectors,
                    meta=np.array(json.dumps(meta, ensure_ascii=False)),
                )
            _replace_with_retry(tmp, target)
        finally:
            tmp.unlink(missing_ok=True)

    @classmethod
    def load(cls, index_dir: Path) -> "VectorIndex | None":
        path = Path(index_dir) / INDEX_FILE
        if not path.is_file():
            return None
        # 파일 핸들을 짧게 잡고 배열은 메모리로 복사한다 (Windows 에서 재색인이 막히지 않게)
        with np.load(path, allow_pickle=False) as data:
            post_vectors = np.array(data["post_vectors"])
            clause_vectors = np.array(data["clause_vectors"])
            meta = json.loads(str(data["meta"][()]))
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
            fingerprint=meta.get("fingerprint"),
        )


def _replace_with_retry(source: Path, target: Path) -> None:
    """서버가 읽는 중이면 Windows 에서 PermissionError 가 나므로 잠깐 쉬며 다시 시도한다."""
    for attempt in range(INDEX_REPLACE_RETRIES + 1):
        try:
            os.replace(source, target)
            return
        except PermissionError:
            if attempt == INDEX_REPLACE_RETRIES:
                raise
            time.sleep(INDEX_REPLACE_BACKOFF_SECONDS)


def compute_fingerprint(post_ids: list[str], clause_ids: list[str]) -> str:
    """순서가 있는 글 ID와 조항 ID로 만든 안정적인 해시. 개수가 같아도 내용이 바뀌면 달라진다."""
    payload = json.dumps([post_ids, clause_ids], ensure_ascii=False, separators=(",", ":"))
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()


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
        fingerprint=compute_fingerprint(post_ids, clause_ids),
    )
