"""임베딩 구현. 외부 호출 없는 FakeEmbedder 와 OpenAI 임베딩을 제공한다."""
from __future__ import annotations

import hashlib
from typing import Protocol

import numpy as np

from app.config import FAKE_EMBEDDING_DIM, FAKE_EMBEDDING_MODEL, Settings

# OpenAI 호출 설정 (config.py 는 다른 담당 파일이라 여기에 둔다)
OPENAI_MAX_RETRIES = 3
OPENAI_TIMEOUT_SECONDS = 60.0
FAKE_NGRAM_MAX = 3


class EmbeddingError(Exception):
    """임베딩을 만들지 못했을 때. 메시지에 입력 글과 키를 넣지 않는다."""


class Embedder(Protocol):
    model_name: str

    def embed(self, texts: list[str]) -> np.ndarray:
        """float32, shape (n, d), 각 행 L2 정규화."""
        ...


def _normalize_rows(matrix: np.ndarray) -> np.ndarray:
    """행마다 L2 정규화한다. 0 벡터는 그대로 둔다."""
    matrix = matrix.astype(np.float32, copy=False)
    norms = np.linalg.norm(matrix, axis=1, keepdims=True)
    safe = np.where(norms > 0, norms, 1.0).astype(np.float32)
    return (matrix / safe).astype(np.float32)


class FakeEmbedder:
    """글자 n-gram(1~3)을 해싱해 만드는 결정적 가짜 임베딩."""

    model_name = FAKE_EMBEDDING_MODEL

    def __init__(self, dim: int = FAKE_EMBEDDING_DIM) -> None:
        self._dim = dim

    def _embed_one(self, text: str) -> np.ndarray:
        vector = np.zeros(self._dim, dtype=np.float32)
        for n in range(1, FAKE_NGRAM_MAX + 1):
            for i in range(len(text) - n + 1):
                digest = hashlib.blake2b(text[i : i + n].encode("utf-8"), digest_size=8).digest()
                vector[int.from_bytes(digest, "little") % self._dim] += 1.0
        return vector

    def embed(self, texts: list[str]) -> np.ndarray:
        if not texts:
            return np.zeros((0, self._dim), dtype=np.float32)
        matrix = np.stack([self._embed_one(t) for t in texts])
        return _normalize_rows(matrix)


class OpenAIEmbedder:
    """공식 openai SDK 로 임베딩을 만든다."""

    def __init__(
        self,
        api_key: str | None,
        model: str,
        dimensions: int | None,
        batch_size: int,
        client=None,
    ) -> None:
        if batch_size < 1:
            raise ValueError("batch_size 는 1 이상이어야 합니다")
        self._model = model
        self._dimensions = dimensions
        self._batch_size = batch_size
        self.model_name = f"{model}@{dimensions}" if dimensions else model
        if client is None:
            from openai import OpenAI

            client = OpenAI(
                api_key=api_key,
                max_retries=OPENAI_MAX_RETRIES,
                timeout=OPENAI_TIMEOUT_SECONDS,
            )
        self._client = client

    def _embed_batch(self, batch: list[str]) -> np.ndarray:
        kwargs: dict = {"input": batch, "model": self._model}
        if self._dimensions is not None:
            kwargs["dimensions"] = self._dimensions
        try:
            response = self._client.embeddings.create(**kwargs)
            items = sorted(response.data, key=lambda item: item.index)
            if len(items) != len(batch):
                raise EmbeddingError("임베딩 응답 개수가 요청과 다릅니다")
            return np.array([item.embedding for item in items], dtype=np.float32)
        except EmbeddingError:
            raise
        except Exception as exc:  # SDK 예외 종류가 많아 한곳에서 감싼다
            raise EmbeddingError(f"임베딩 호출에 실패했습니다 ({type(exc).__name__})") from None

    def embed(self, texts: list[str]) -> np.ndarray:
        if not texts:
            return np.zeros((0, self._dimensions or 0), dtype=np.float32)
        parts = [
            self._embed_batch(texts[start : start + self._batch_size])
            for start in range(0, len(texts), self._batch_size)
        ]
        return _normalize_rows(np.concatenate(parts, axis=0))


def create_embedder(settings: Settings) -> Embedder:
    provider = settings.embedding_provider
    if provider == "fake":
        return FakeEmbedder()
    if provider == "openai":
        if not settings.openai_api_key:
            raise EmbeddingError("OPENAI_API_KEY 가 없습니다")
        return OpenAIEmbedder(
            api_key=settings.openai_api_key,
            model=settings.embedding_model,
            dimensions=settings.embedding_dimensions,
            batch_size=settings.embedding_batch_size,
        )
    raise EmbeddingError(f"알 수 없는 EMBEDDING_PROVIDER 입니다: {provider}")
