"""요청·응답 스키마 (docs/planning/04-api.md 2부)."""
from typing import Annotated

from pydantic import BaseModel, Field, StrictInt, StrictStr, field_validator

from app.config import TEXT_MAX_CHARS, TOP_K_MAX, TOP_K_MIN

TopK = Annotated[StrictInt, Field(ge=TOP_K_MIN, le=TOP_K_MAX)]


def _reject_blank(value: str) -> str:
    if not value.strip():
        raise ValueError("공백만 있는 값은 받지 않는다")
    return value


class PostSearchRequest(BaseModel):
    text: str = Field(min_length=1, max_length=TEXT_MAX_CHARS)
    package_id: str = Field(min_length=1)
    top_k: TopK
    exclude_post_ids: list[StrictStr] = Field(default_factory=list)

    _check_text = field_validator("text")(_reject_blank)

    @field_validator("exclude_post_ids", mode="before")
    @classmethod
    def _null_to_empty(cls, value):
        # 계약상 없어도 되는 값이고, Spring 의 Jackson 은 기본으로 null 을 보낸다
        return [] if value is None else value


class PostSearchHit(BaseModel):
    post_id: str
    score: float


class PostSearchResponse(BaseModel):
    results: list[PostSearchHit]


class ManualSearchRequest(BaseModel):
    query: str = Field(min_length=1, max_length=TEXT_MAX_CHARS)
    top_k: TopK

    _check_query = field_validator("query")(_reject_blank)


class ManualSearchHit(BaseModel):
    clause_id: str
    score: float


class ManualSearchResponse(BaseModel):
    results: list[ManualSearchHit]


class HealthResponse(BaseModel):
    status: str
    post_count: int
    clause_count: int
    embedding_model: str
    index_built_at: str
    fingerprint: str | None = None


class ErrorResponse(BaseModel):
    detail: str
