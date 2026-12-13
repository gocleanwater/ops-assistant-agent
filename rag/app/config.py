"""RAG 서버 설정과 상수. 값은 이 파일 한 곳에서만 정한다."""
from functools import lru_cache
from pathlib import Path

from pydantic_settings import BaseSettings, SettingsConfigDict

API_PREFIX = "/rag/v1"
TOKEN_HEADER = "X-Internal-Token"
TEXT_MAX_CHARS = 4000
TOP_K_MIN = 1
TOP_K_MAX = 50
# 색인은 파일 하나(벡터 둘과 메타)로 두어 한 번의 os.replace 로 바꾼다
INDEX_FILE = "index.npz"
# Windows 에서 서버가 파일을 읽는 순간 replace 가 PermissionError 로 실패할 수 있어 다시 시도한다
INDEX_REPLACE_RETRIES = 5
INDEX_REPLACE_BACKOFF_SECONDS = 0.2
FAKE_EMBEDDING_MODEL = "fake-hash-ngram"
FAKE_EMBEDDING_DIM = 256
FAKE_NGRAM_MAX = 3
# Spring 이 RAG 서버를 부를 때 기다리는 시간 제한(초)
SPRING_RAG_TIMEOUT_SECONDS = 10.0
# OpenAI 임베딩 호출. 색인 만들기는 길게 기다린다.
# 질의는 최악의 경우에도 timeout x (재시도 + 1) + 여유 1초가 SPRING_RAG_TIMEOUT_SECONDS 보다 짧아야 한다
OPENAI_MAX_RETRIES = 3
OPENAI_TIMEOUT_SECONDS = 60.0
OPENAI_QUERY_MAX_RETRIES = 1
OPENAI_QUERY_TIMEOUT_SECONDS = 4.0


class Settings(BaseSettings):
    """환경 변수와 .env 에서 읽는 설정."""

    model_config = SettingsConfigDict(env_file=".env", extra="ignore", case_sensitive=False)

    rag_internal_token: str | None = None
    embedding_provider: str = "openai"
    embedding_model: str = "text-embedding-3-large"
    embedding_dimensions: int | None = 1024
    embedding_batch_size: int = 100
    # 로컬 모델이 올라갈 장치(예: "cuda:0", "cpu"). 비우면 라이브러리가 고른다
    embedding_device: str = ""
    openai_api_key: str | None = None
    rag_post_ids_path: Path | None = None
    rag_reviews_path: Path | None = None
    rag_inquiries_path: Path | None = None
    rag_manual_dir: Path | None = None
    rag_seed_plan_path: Path | None = None
    rag_index_dir: Path = Path(".index")


@lru_cache
def get_settings() -> Settings:
    return Settings()
