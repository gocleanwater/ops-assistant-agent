from pathlib import Path

import pytest

from app.sources import load_clause_docs, load_post_docs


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
