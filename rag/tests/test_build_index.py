import pytest

import app.build_index as build_index_module
from app.build_index import main
from app.config import get_settings
from app.index_store import VectorIndex

ENV_NAMES = (
    "RAG_POST_IDS_PATH",
    "RAG_REVIEWS_PATH",
    "RAG_INQUIRIES_PATH",
    "RAG_MANUAL_DIR",
    "RAG_INDEX_DIR",
    "EMBEDDING_PROVIDER",
    "OPENAI_API_KEY",
)


@pytest.fixture
def env(monkeypatch, tmp_path):
    """개발자 로컬 .env 와 환경 변수의 영향을 끊고 fake 임베더로 돌린다."""
    work = tmp_path / "work"
    work.mkdir()
    monkeypatch.chdir(work)  # .env 가 없는 폴더
    for name in ENV_NAMES:
        monkeypatch.delenv(name, raising=False)
    monkeypatch.setenv("EMBEDDING_PROVIDER", "fake")
    get_settings.cache_clear()
    yield monkeypatch
    get_settings.cache_clear()


def _set_inputs(env, fixtures_dir, index_dir):
    env.setenv("RAG_POST_IDS_PATH", str((fixtures_dir / "post-ids.csv").resolve()))
    env.setenv("RAG_REVIEWS_PATH", str((fixtures_dir / "reviews.csv").resolve()))
    env.setenv("RAG_INQUIRIES_PATH", str((fixtures_dir / "inquiries.jsonl").resolve()))
    env.setenv("RAG_MANUAL_DIR", str((fixtures_dir / "manual").resolve()))
    env.setenv("RAG_INDEX_DIR", str(index_dir.resolve()))


def test_main_builds_index(env, fixtures_dir, tmp_path):
    index_dir = tmp_path / "idx"
    _set_inputs(env, fixtures_dir, index_dir)
    assert main([]) == 0
    index = VectorIndex.load(index_dir)
    assert index is not None
    assert len(index.post_ids) == 13
    assert len(index.clause_ids) == 7


def test_main_missing_env_returns_2(env):
    assert main([]) == 2


def test_main_bad_input_returns_1(env, fixtures_dir, tmp_path):
    _set_inputs(env, fixtures_dir, tmp_path / "idx")
    env.setenv("RAG_POST_IDS_PATH", str((tmp_path / "없는파일.csv").resolve()))
    assert main([]) == 1


def test_main_oserror_returns_1_without_traceback(env, fixtures_dir, tmp_path, capsys):
    index_file = tmp_path / "이미_있는_파일"
    index_file.write_text("x", encoding="utf-8")
    _set_inputs(env, fixtures_dir, index_file)  # RAG_INDEX_DIR 이 파일을 가리킨다
    assert main([]) == 1
    assert "Traceback" not in capsys.readouterr().err


def test_main_valueerror_returns_1_without_traceback(env, fixtures_dir, tmp_path, capsys):
    _set_inputs(env, fixtures_dir, tmp_path / "idx")

    def boom(*args, **kwargs):
        raise ValueError("테스트용 오류")

    env.setattr(build_index_module, "build_index", boom)  # 실제 API 를 부르지 않는다
    assert main([]) == 1
    assert "Traceback" not in capsys.readouterr().err
