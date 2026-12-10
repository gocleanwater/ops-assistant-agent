"""RAG 서버 설정과 상수. 값은 이 파일 한 곳에서만 정한다."""
from functools import lru_cache
from pathlib import Path

from pydantic_settings import BaseSettings, SettingsConfigDict

API_PREFIX = "/rag/v1"
TOKEN_HEADER = "X-Internal-Token"
TEXT_MAX_CHARS = 4000
TOP_K_MIN = 1
TOP_K_MAX = 50
INDEX_VECTORS_FILE = "vectors.npz"
INDEX_META_FILE = "meta.json"
FAKE_EMBEDDING_MODEL = "fake-hash-ngram"
FAKE_EMBEDDING_DIM = 256


class Settings(BaseSettings):
    """환경 변수와 .env 에서 읽는 설정."""

    model_config = SettingsConfigDict(env_file=".env", extra="ignore", case_sensitive=False)

    rag_internal_token: str | None = None
    embedding_provider: str = "openai"
    embedding_model: str = "text-embedding-3-large"
    embedding_dimensions: int | None = 1024
    embedding_batch_size: int = 100
    openai_api_key: str | None = None
    rag_post_ids_path: Path | None = None
    rag_reviews_path: Path | None = None
    rag_inquiries_path: Path | None = None
    rag_manual_dir: Path | None = None
    rag_index_dir: Path = Path(".index")


@lru_cache
def get_settings() -> Settings:
    return Settings()
