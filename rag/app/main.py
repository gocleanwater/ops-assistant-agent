"""RAG 검색 서버 (docs/planning/04-api.md 2부). 검색만 하고 글 본문은 돌려주지 않는다."""
from __future__ import annotations

import hmac
import logging
import threading
from pathlib import Path

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from app.config import (
    API_PREFIX,
    INDEX_FILE,
    TOKEN_HEADER,
    Settings,
    get_settings,
)
from app.embedding import Embedder, EmbeddingError, create_embedder
from app.index_store import VectorIndex
from app.schemas import (
    HealthResponse,
    ManualSearchHit,
    ManualSearchRequest,
    ManualSearchResponse,
    PostSearchHit,
    PostSearchRequest,
    PostSearchResponse,
)

logger = logging.getLogger("rag")

SEARCH_POSTS_PATH = f"{API_PREFIX}/search/posts"
SEARCH_MANUAL_PATH = f"{API_PREFIX}/search/manual"
HEALTH_PATH = f"{API_PREFIX}/health"
PROTECTED_PATHS = frozenset({SEARCH_POSTS_PATH, SEARCH_MANUAL_PATH, HEALTH_PATH})

DETAIL_UNAUTHORIZED = "unauthorized"
DETAIL_INDEX_NOT_READY = "index not ready"
DETAIL_EMBEDDING_FAILED = "embedding failed"
DETAIL_INTERNAL_ERROR = "internal error"


def _error(status_code: int, detail: str) -> JSONResponse:
    return JSONResponse(status_code=status_code, content={"detail": detail})


class IndexHolder:
    """색인 파일(index.npz)의 수정 시각과 크기가 바뀌면 다시 읽는다. 서버를 다시 띄우지 않아도 된다."""

    def __init__(self, index_dir: Path, embedder: Embedder) -> None:
        self._index_path = Path(index_dir) / INDEX_FILE
        self._index_dir = Path(index_dir)
        self._embedder = embedder
        self._lock = threading.Lock()
        self._stamp: tuple[int, int] | None = None  # 성공적으로 "읽은" 파일 상태
        self._index: VectorIndex | None = None
        self._warned_stamp: tuple[int, int] | None = None  # 경고를 이미 남긴 파일 상태

    def _current_stamp(self) -> tuple[int, int] | None:
        try:
            stat = self._index_path.stat()
        except OSError:
            return None
        return (stat.st_mtime_ns, stat.st_size)

    def _warn_once(self, stamp: tuple[int, int], message: str, *args) -> None:
        if self._warned_stamp != stamp:
            self._warned_stamp = stamp
            logger.warning(message, *args)

    def get(self) -> VectorIndex | None:
        with self._lock:
            stamp = self._current_stamp()
            if stamp is None:
                self._stamp, self._index = None, None
                return None
            if stamp == self._stamp:
                return self._index
            try:
                index = VectorIndex.load(self._index_dir)
            except PermissionError as exc:
                # Windows 에서 재색인 중 파일이 잠깐 잠긴 경우. 옛 색인이 있으면 계속 쓰고, 다음 요청에서 다시 읽는다
                self._warn_once(stamp, "색인을 읽지 못했습니다 (%s)", type(exc).__name__)
                if self._index is not None:
                    return self._index
                self._stamp = None
                return None
            except Exception as exc:  # 읽기 실패는 "읽음"으로 기억하지 않아 다음 요청에서 다시 시도한다
                self._stamp, self._index = None, None
                self._warn_once(stamp, "색인을 읽지 못했습니다 (%s)", type(exc).__name__)
                return None
            self._stamp = stamp
            self._index = self._check_model(index, stamp)
            return self._index

    def _check_model(self, index: VectorIndex | None, stamp: tuple[int, int]) -> VectorIndex | None:
        if index is None:
            return None
        if index.embedding_model != self._embedder.model_name:
            self._warn_once(
                stamp,
                "색인의 임베딩 모델(%s)이 현재 모델(%s)과 달라 색인을 쓰지 않습니다",
                index.embedding_model,
                self._embedder.model_name,
            )
            return None
        return index


def _validation_detail(exc: RequestValidationError) -> str:
    """어떤 필드가 왜 틀렸는지만 한 문장으로 적는다. 요청 값(input)은 넣지 않는다."""
    errors = exc.errors()
    if not errors:
        return "요청 형식이 올바르지 않습니다"
    first = errors[0]
    if first.get("type") == "json_invalid":  # 글자 위치 같은 파서 메시지는 쓰지 않는다
        return "본문: JSON 형식이 올바르지 않습니다"
    fields = [str(part) for part in first.get("loc", ()) if part != "body"]
    field = ".".join(fields) if fields else "본문"
    reason = str(first.get("msg", "값이 올바르지 않습니다"))
    return f"{field}: {reason}"


def create_app(settings: Settings | None = None, embedder: Embedder | None = None) -> FastAPI:
    settings = settings or get_settings()
    token = settings.rag_internal_token
    if not token:
        raise RuntimeError("RAG_INTERNAL_TOKEN 이 설정되지 않아 서버를 시작할 수 없습니다")
    token_bytes = token.encode("utf-8")
    embedder = embedder or create_embedder(settings, for_query=True)
    holder = IndexHolder(settings.rag_index_dir, embedder)

    # 공개 URL 로 배포되는 내부 서버라 문서 화면을 끈다
    # redirect_slashes 를 꺼서 `/health/` 같은 경로가 토큰 검사 없이 307 을 주지 않게 한다
    app = FastAPI(
        title="ops-assistant RAG",
        docs_url=None,
        redoc_url=None,
        openapi_url=None,
        redirect_slashes=False,
    )

    # 인증은 미들웨어에서 본문 검증보다 먼저 한다. 순서: 401 -> 400 -> 503
    @app.middleware("http")
    async def check_token(request: Request, call_next):
        if request.url.path in PROTECTED_PATHS:
            given = request.headers.get(TOKEN_HEADER, "")
            if not hmac.compare_digest(given.encode("utf-8"), token_bytes):
                return _error(401, DETAIL_UNAUTHORIZED)
        return await call_next(request)

    @app.exception_handler(RequestValidationError)
    async def on_validation_error(request: Request, exc: RequestValidationError):
        return _error(400, _validation_detail(exc))

    @app.exception_handler(Exception)
    async def on_unhandled(request: Request, exc: Exception):
        logger.error("처리되지 않은 예외 (%s)", type(exc).__name__)
        return _error(500, DETAIL_INTERNAL_ERROR)

    def embed_query(text: str):
        try:
            return embedder.embed([text])[0]
        except EmbeddingError:
            logger.warning("질의 임베딩에 실패했습니다")
            return None

    # 본문 검증은 함수 호출 전에 끝나므로 색인 확인(503)은 항상 400 뒤에 온다
    @app.post(SEARCH_POSTS_PATH, response_model=PostSearchResponse)
    def search_posts(body: PostSearchRequest):
        index = holder.get()
        if index is None:
            return _error(503, DETAIL_INDEX_NOT_READY)
        vector = embed_query(body.text)
        if vector is None:
            return _error(503, DETAIL_EMBEDDING_FAILED)
        hits = index.search_posts(vector, body.package_id, body.top_k, body.exclude_post_ids)
        return PostSearchResponse(results=[PostSearchHit(post_id=i, score=s) for i, s in hits])

    @app.post(SEARCH_MANUAL_PATH, response_model=ManualSearchResponse)
    def search_manual(body: ManualSearchRequest):
        index = holder.get()
        if index is None:
            return _error(503, DETAIL_INDEX_NOT_READY)
        vector = embed_query(body.query)
        if vector is None:
            return _error(503, DETAIL_EMBEDDING_FAILED)
        hits = index.search_clauses(vector, body.top_k)
        return ManualSearchResponse(results=[ManualSearchHit(clause_id=i, score=s) for i, s in hits])

    @app.get(HEALTH_PATH, response_model=HealthResponse)
    def health():
        index = holder.get()
        if index is None:
            return _error(503, DETAIL_INDEX_NOT_READY)
        return HealthResponse(
            status="ok",
            post_count=len(index.post_ids),
            clause_count=len(index.clause_ids),
            embedding_model=index.embedding_model,
            index_built_at=index.built_at,
            fingerprint=index.fingerprint,
        )

    return app


_app: FastAPI | None = None
_app_lock = threading.Lock()


def __getattr__(name: str):
    """`uvicorn app.main:app` 용. 처음 접근할 때만 만들어, import 만으로는 환경 변수를 요구하지 않는다."""
    global _app
    if name == "app":
        with _app_lock:
            if _app is None:
                _app = create_app()
            return _app
    raise AttributeError(f"module {__name__!r} has no attribute {name!r}")
