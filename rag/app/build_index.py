"""색인 만들기 명령: python -m app.build_index"""
from __future__ import annotations

import logging
import sys
import time
from pathlib import Path

from app.config import get_settings
from app.embedding import EmbeddingError, create_embedder
from app.index_store import build_index
from app.sources import SourceError, load_clause_docs, load_post_docs

logger = logging.getLogger("rag.build_index")

# 해당 channel 글이 없으면 파일이 없어도 되도록 존재하지 않는 경로를 넘긴다
_MISSING_PATH = Path("__missing__")


def main(argv: list[str] | None = None) -> int:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
    settings = get_settings()
    missing = [
        name
        for name, value in (
            ("RAG_POST_IDS_PATH", settings.rag_post_ids_path),
            ("RAG_MANUAL_DIR", settings.rag_manual_dir),
        )
        if value is None
    ]
    if missing:
        logger.error("필요한 환경 변수가 없습니다: %s", ", ".join(missing))
        return 2

    started = time.monotonic()
    try:
        post_docs = load_post_docs(
            settings.rag_post_ids_path,
            settings.rag_reviews_path or _MISSING_PATH,
            settings.rag_inquiries_path or _MISSING_PATH,
        )
        clause_docs = load_clause_docs(settings.rag_manual_dir)
        embedder = create_embedder(settings)
        index = build_index(post_docs, clause_docs, embedder)
        index.save(settings.rag_index_dir)
    except (SourceError, EmbeddingError) as exc:
        logger.error("색인을 만들지 못했습니다: %s", exc)
        return 1
    except (OSError, ValueError) as exc:
        # traceback 없이 종류와 메시지만 남긴다
        logger.error("색인을 만들지 못했습니다: %s: %s", type(exc).__name__, exc)
        return 1

    logger.info(
        "색인 완료: 글 %d건, 조항 %d건, 임베딩 모델 %s, 색인 폴더 %s, %.1f초",
        len(post_docs),
        len(clause_docs),
        index.embedding_model,
        settings.rag_index_dir,
        time.monotonic() - started,
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
