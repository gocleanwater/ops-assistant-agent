"""색인 입력 읽기. 오류 메시지에는 ID와 파일 이름만 넣고 본문은 넣지 않는다."""
import csv
import json
import re
from dataclasses import dataclass
from pathlib import Path

POST_IDS_REQUIRED = ("post_id", "channel", "source_ref", "package_id", "lang")
REVIEWS_REQUIRED = ("id", "body")
CHANNEL_REVIEW = "REVIEW"
CHANNEL_INQUIRY = "INQUIRY"
CLAUSE_HEADING = re.compile(r"^## (M-\d+)\b.*$")
ANY_HEADING = re.compile(r"^## ")


@dataclass(frozen=True)
class PostDoc:
    post_id: str
    package_id: str
    text: str


@dataclass(frozen=True)
class ClauseDoc:
    clause_id: str
    text: str


class SourceError(Exception):
    """입력 파일 문제. 본문 없이 ID와 파일 이름만 담는다."""


def _read_csv(path: Path, required: tuple[str, ...]) -> list[dict[str, str]]:
    if not path.is_file():
        raise SourceError(f"파일 없음: {path.name}")
    with path.open(encoding="utf-8-sig", newline="") as f:
        reader = csv.DictReader(f)
        missing = [c for c in required if c not in (reader.fieldnames or [])]
        if missing:
            raise SourceError(f"필수 열 없음: {path.name} ({', '.join(missing)})")
        return list(reader)


def _read_jsonl(path: Path) -> dict[str, str]:
    """id -> body."""
    if not path.is_file():
        raise SourceError(f"파일 없음: {path.name}")
    bodies: dict[str, str] = {}
    with path.open(encoding="utf-8-sig") as f:
        for line_no, line in enumerate(f, start=1):
            if not line.strip():
                continue
            try:
                obj = json.loads(line)
            except json.JSONDecodeError:
                raise SourceError(f"JSON 형식 오류: {path.name} {line_no}번째 줄") from None
            if not isinstance(obj, dict) or "id" not in obj:
                raise SourceError(f"필수 키 없음: {path.name} {line_no}번째 줄")
            bodies[str(obj["id"])] = obj.get("body") or ""
    return bodies


def load_post_docs(post_ids_path: Path, reviews_path: Path, inquiries_path: Path) -> list[PostDoc]:
    rows = _read_csv(post_ids_path, POST_IDS_REQUIRED)
    seen: set[str] = set()
    for row in rows:
        post_id = row["post_id"]
        if post_id in seen:
            raise SourceError(f"post_id 중복: {post_id} ({post_ids_path.name})")
        seen.add(post_id)
        if row["channel"] not in (CHANNEL_REVIEW, CHANNEL_INQUIRY):
            raise SourceError(f"모르는 channel: {post_id} ({post_ids_path.name})")
        if not row["package_id"].strip():
            raise SourceError(f"package_id 비어 있음: {post_id} ({post_ids_path.name})")

    channels = {r["channel"] for r in rows}
    review_bodies: dict[str, str] = {}
    if CHANNEL_REVIEW in channels:
        review_bodies = {r["id"]: r["body"] for r in _read_csv(reviews_path, REVIEWS_REQUIRED)}
    inquiry_bodies: dict[str, str] = {}
    if CHANNEL_INQUIRY in channels:
        inquiry_bodies = _read_jsonl(inquiries_path)

    docs: list[PostDoc] = []
    for row in rows:
        post_id = row["post_id"]
        if row["channel"] == CHANNEL_REVIEW:
            source, name, key = review_bodies, reviews_path.name, row["source_ref"]
        else:
            source, name, key = inquiry_bodies, inquiries_path.name, post_id
        if key not in source:
            raise SourceError(f"본문을 찾을 수 없음: {post_id} ({name})")
        text = source[key]
        if not text or not text.strip():
            raise SourceError(f"본문이 비어 있음: {post_id} ({name})")
        docs.append(PostDoc(post_id=post_id, package_id=row["package_id"], text=text))
    return docs


def load_clause_docs(manual_dir: Path) -> list[ClauseDoc]:
    if not manual_dir.is_dir():
        raise SourceError(f"폴더 없음: {manual_dir.name}")
    clauses: list[ClauseDoc] = []
    seen: set[str] = set()
    for path in sorted(manual_dir.glob("*.md"), key=lambda p: p.name):
        current_id: str | None = None
        buf: list[str] = []

        def flush() -> None:
            if current_id is None:
                return
            if current_id in seen:
                raise SourceError(f"조항 ID 중복: {current_id}")
            seen.add(current_id)
            clauses.append(ClauseDoc(clause_id=current_id, text="\n".join(buf).strip()))

        text = path.read_text(encoding="utf-8-sig")
        for line in text.splitlines():
            match = CLAUSE_HEADING.match(line)
            if match:
                flush()
                current_id = f"{path.stem}#{match.group(1)}"
                buf = [line]
            elif ANY_HEADING.match(line):
                flush()
                current_id, buf = None, []
            elif current_id is not None:
                buf.append(line)
        flush()
    if not clauses:
        raise SourceError(f"조항이 없음: {manual_dir.name}")
    return clauses
