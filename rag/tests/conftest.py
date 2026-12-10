from pathlib import Path

import pytest

from app.config import get_settings
from app.sources import load_clause_docs, load_post_docs


_ENV_PREFIXES = ("RAG_", "EMBEDDING_")
_ENV_NAMES = ("OPENAI_API_KEY",)


@pytest.fixture(autouse=True)
def _isolate_env(request, monkeypatch):
    """개발자 로컬 환경 변수가 테스트에 섞이지 않게 비운다. live 점검 테스트는 실제 설정을 써야 하므로 제외한다."""
    if request.node.get_closest_marker("live"):
        yield
        return
    import os

    for name in list(os.environ):
        if name.upper().startswith(_ENV_PREFIXES) or name.upper() in _ENV_NAMES:
            monkeypatch.delenv(name, raising=False)
    get_settings.cache_clear()
    yield
    get_settings.cache_clear()


@pytest.fixture
def fixtures_dir() -> Path:
    return Path(__file__).parent / "fixtures"


@pytest.fixture
def sample_post_docs(fixtures_dir):
    return load_post_docs(
        fixtures_dir / "post-ids.csv",
        fixtures_dir / "reviews.csv",
        fixtures_dir / "inquiries.jsonl",
    )


@pytest.fixture
def sample_clause_docs(fixtures_dir):
    return load_clause_docs(fixtures_dir / "manual")
