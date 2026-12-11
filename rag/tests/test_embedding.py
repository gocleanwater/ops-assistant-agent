from types import SimpleNamespace

import numpy as np
import pytest

from app.config import (
    FAKE_EMBEDDING_DIM,
    FAKE_EMBEDDING_MODEL,
    OPENAI_MAX_RETRIES,
    OPENAI_QUERY_MAX_RETRIES,
    OPENAI_QUERY_TIMEOUT_SECONDS,
    OPENAI_TIMEOUT_SECONDS,
    SPRING_RAG_TIMEOUT_SECONDS,
    Settings,
)
from app.embedding import (
    EmbeddingError,
    FakeEmbedder,
    OpenAIEmbedder,
    create_embedder,
)


def test_fake_결정적이고_정규화됨():
    e = FakeEmbedder()
    a = e.embed(["결제가 안 돼요", "로그인 오류"])
    b = e.embed(["결제가 안 돼요", "로그인 오류"])
    assert a.dtype == np.float32
    assert a.shape == (2, FAKE_EMBEDDING_DIM)
    assert np.array_equal(a, b)
    assert np.allclose(np.linalg.norm(a, axis=1), 1.0, atol=1e-5)
    assert e.model_name == FAKE_EMBEDDING_MODEL


def test_fake_빈_목록과_빈_글():
    e = FakeEmbedder()
    assert e.embed([]).shape == (0, FAKE_EMBEDDING_DIM)
    v = e.embed([""])
    assert not np.isnan(v).any()
    assert np.all(v == 0)


def test_fake_비슷한_글이_더_높다():
    e = FakeEmbedder()
    q, near, far = e.embed(["결제 오류가 발생합니다", "결제 오류가 났어요", "캐릭터 일러스트 멋져요"])
    assert float(q @ near) > float(q @ far)


class FakeClient:
    """embeddings.create 를 흉내 낸다. 응답 순서를 일부러 뒤집는다."""

    def __init__(self, dim=4, fail=False):
        self.calls = []
        self.dim = dim
        self.fail = fail
        self.embeddings = SimpleNamespace(create=self._create)

    def _create(self, **kwargs):
        self.calls.append(kwargs)
        if self.fail:
            raise RuntimeError("비밀 글 본문 SECRET")
        data = []
        for i, text in enumerate(kwargs["input"]):
            vec = [float(len(text)), 1.0, 0.0, 0.0][: self.dim]
            data.append(SimpleNamespace(index=i, embedding=vec))
        return SimpleNamespace(data=list(reversed(data)))


def test_openai_배치_순서_정규화_dimensions():
    client = FakeClient()
    e = OpenAIEmbedder("k", "m", 4, 2, client=client)
    out = e.embed(["a", "bbb", "cc"])
    assert [len(c["input"]) for c in client.calls] == [2, 1]
    assert all(c["dimensions"] == 4 and c["model"] == "m" for c in client.calls)
    assert out.dtype == np.float32 and out.shape == (3, 4)
    assert np.allclose(np.linalg.norm(out, axis=1), 1.0, atol=1e-5)
    # 순서: 글 길이가 다르므로 첫 성분 비율이 달라야 한다
    assert out[1, 0] > out[0, 0]
    assert e.model_name == "m@4"


def test_openai_dimensions_없으면_인자_안_보냄():
    client = FakeClient()
    e = OpenAIEmbedder("k", "m", None, 10, client=client)
    e.embed(["a"])
    assert "dimensions" not in client.calls[0]
    assert e.model_name == "m"


def test_openai_오류는_감싸고_본문을_숨김():
    e = OpenAIEmbedder("k", "m", 4, 10, client=FakeClient(fail=True))
    with pytest.raises(EmbeddingError) as info:
        e.embed(["x"])
    assert "SECRET" not in str(info.value)


def test_openai_빈_목록은_호출_없음():
    client = FakeClient()
    e = OpenAIEmbedder("k", "m", 4, 10, client=client)
    assert e.embed([]).shape == (0, 4)
    assert client.calls == []


def test_create_embedder_분기():
    assert isinstance(create_embedder(Settings(_env_file=None, embedding_provider="fake")), FakeEmbedder)
    with pytest.raises(EmbeddingError, match="OPENAI_API_KEY"):
        create_embedder(Settings(_env_file=None, embedding_provider="openai", openai_api_key=None))
    with pytest.raises(EmbeddingError):
        create_embedder(Settings(_env_file=None, embedding_provider="nope"))
    e = create_embedder(Settings(_env_file=None, embedding_provider="openai", openai_api_key="test-key"))
    assert isinstance(e, OpenAIEmbedder)
    assert e.model_name == "text-embedding-3-large@1024"


def _capture_openai(monkeypatch):
    """openai.OpenAI 를 가짜로 바꿔 생성 인자만 모은다. 실제 호출은 없다."""
    import openai

    captured = {}

    class FakeOpenAI:
        def __init__(self, **kwargs):
            captured.update(kwargs)

    monkeypatch.setattr(openai, "OpenAI", FakeOpenAI)
    return captured


def test_create_embedder_질의용은_짧은_제한(monkeypatch):
    settings = Settings(_env_file=None, embedding_provider="openai", openai_api_key="test-key")
    captured = _capture_openai(monkeypatch)
    query = create_embedder(settings, for_query=True)
    assert captured["timeout"] == OPENAI_QUERY_TIMEOUT_SECONDS == 4.0
    assert captured["max_retries"] == OPENAI_QUERY_MAX_RETRIES == 1
    captured.clear()
    bulk = create_embedder(settings)
    assert captured["timeout"] == OPENAI_TIMEOUT_SECONDS == 60.0
    assert captured["max_retries"] == OPENAI_MAX_RETRIES == 3
    assert query.model_name == bulk.model_name


def test_create_embedder_fake는_for_query와_무관():
    settings = Settings(_env_file=None, embedding_provider="fake")
    assert isinstance(create_embedder(settings, for_query=True), FakeEmbedder)


def test_질의_임베딩_최악_시간이_Spring_제한보다_짧다():
    worst = OPENAI_QUERY_TIMEOUT_SECONDS * (OPENAI_QUERY_MAX_RETRIES + 1) + 1.0  # 여유 1초
    assert worst < SPRING_RAG_TIMEOUT_SECONDS
