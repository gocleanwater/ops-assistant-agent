"""색인 입력 읽기. 오류 메시지에는 파일 이름, 줄 번호, post-ids.csv 의 post_id 만 넣는다.

reviews.csv, inquiries.jsonl 에서 읽은 값(id, 본문)은 행이 깨지면 본문 조각일 수 있어 메시지에 넣지 않는다.
"""
import csv
import json
import re
from dataclasses import dataclass
from pathlib import Path

POST_IDS_REQUIRED = ("post_id", "channel", "source_ref", "package_id", "lang")
REVIEWS_REQUIRED = ("id", "body")
CHANNEL_REVIEW = "REVIEW"
CHANNEL_INQUIRY = "INQUIRY"
# 머리말은 앞 공백 0~3칸까지 허용한다. 밑줄(setext) 머리말은 다루지 않는다
CLAUSE_HEADING = re.compile(r"^ {0,3}## (M-\d+)\b.*$")
ANY_HEADING = re.compile(r"^ {0,3}#{1,6}\s")
FENCE_OPEN = re.compile(r"^ {0,3}(`{3,}|~{3,})(.*)$")
# 닫는 펜스는 정보 문자열이 없는 줄이어야 한다
FENCE_CLOSE = re.compile(r"^ {0,3}(`{3,}|~{3,})\s*$")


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
    """입력 파일 문제. 본문과 원본 파일의 값 없이 파일 이름, 줄 번호, post_id 만 담는다."""


def _read_csv(path: Path, required: tuple[str, ...]) -> list[tuple[int, dict[str, str | None]]]:
    """(줄 번호, 행) 목록. 열이 모자란 행의 값은 None 으로 남는다."""
    if not path.is_file():
        raise SourceError(f"파일 없음: {path.name}")
    try:
        with path.open(encoding="utf-8-sig", newline="") as f:
            reader = csv.DictReader(f)
            missing = [c for c in required if c not in (reader.fieldnames or [])]
            if missing:
                raise SourceError(f"필수 열 없음: {path.name} ({', '.join(missing)})")
            return [(reader.line_num, row) for row in reader]
    except csv.Error:
        # csv.Error 메시지를 그대로 쓰지 않는다. 줄 번호는 읽다 멈춘 위치다
        raise SourceError(f"CSV 형식 오류: {path.name} {reader.line_num}번째 줄 근처") from None
    except UnicodeDecodeError:
        raise SourceError(f"UTF-8 로 읽을 수 없음: {path.name}") from None


def _check_columns(path: Path, line_no: int, row: dict, required: tuple[str, ...]) -> None:
    """필수 열 값이 None(열 개수 부족)이면 파일 이름과 줄 번호만 담아 멈춘다. 깨진 행의 값은 넣지 않는다."""
    if any(row.get(c) is None for c in required):
        raise SourceError(f"열 개수 부족: {path.name} {line_no}번째 줄")


def _read_jsonl(path: Path) -> dict[str, str]:
    """id -> body. 원본 전체에서 id 가 겹치면 멈춘다."""
    if not path.is_file():
        raise SourceError(f"파일 없음: {path.name}")
    bodies: dict[str, str] = {}
    try:
        with path.open(encoding="utf-8-sig") as f:
            for line_no, line in enumerate(f, start=1):
                if not line.strip():
                    continue
                try:
                    obj = json.loads(line)
                except json.JSONDecodeError:
                    raise SourceError(f"JSON 형식 오류: {path.name} {line_no}번째 줄") from None
                if not isinstance(obj, dict):
                    raise SourceError(f"JSON 객체가 아님: {path.name} {line_no}번째 줄")
                if "id" not in obj or "body" not in obj:
                    raise SourceError(f"필수 키 없음: {path.name} {line_no}번째 줄")
                if not isinstance(obj["id"], str):
                    raise SourceError(f"id 가 문자열이 아님: {path.name} {line_no}번째 줄")
                if not isinstance(obj["body"], str):
                    raise SourceError(f"body 가 문자열이 아님: {path.name} {line_no}번째 줄")
                if obj["id"] in bodies:
                    raise SourceError(f"문의 id 중복: {path.name} {line_no}번째 줄")
                bodies[obj["id"]] = obj["body"]
    except UnicodeDecodeError:
        raise SourceError(f"UTF-8 로 읽을 수 없음: {path.name}") from None
    return bodies


def _read_review_bodies(path: Path) -> dict[str, str]:
    """id -> body. 원본 전체에서 id 가 겹치면 멈춘다."""
    bodies: dict[str, str] = {}
    for line_no, row in _read_csv(path, REVIEWS_REQUIRED):
        _check_columns(path, line_no, row, REVIEWS_REQUIRED)
        if row["id"] in bodies:
            raise SourceError(f"리뷰 id 중복: {path.name} {line_no}번째 줄")
        bodies[row["id"]] = row["body"]
    return bodies


def load_post_docs(post_ids_path: Path, reviews_path: Path, inquiries_path: Path) -> list[PostDoc]:
    rows = []
    seen: set[str] = set()
    for line_no, row in _read_csv(post_ids_path, POST_IDS_REQUIRED):
        _check_columns(post_ids_path, line_no, row, POST_IDS_REQUIRED)
        post_id = row["post_id"]
        if not post_id.strip():
            raise SourceError(f"post_id 비어 있음: {line_no}번째 줄 ({post_ids_path.name})")
        if post_id in seen:
            raise SourceError(f"post_id 중복: {post_id} ({post_ids_path.name})")
        seen.add(post_id)
        if not row["channel"].strip():
            raise SourceError(f"channel 비어 있음: {post_id} ({post_ids_path.name})")
        if row["channel"] not in (CHANNEL_REVIEW, CHANNEL_INQUIRY):
            raise SourceError(f"모르는 channel: {post_id} ({post_ids_path.name})")
        if not row["package_id"].strip():
            raise SourceError(f"package_id 비어 있음: {post_id} ({post_ids_path.name})")
        if row["channel"] == CHANNEL_REVIEW and not row["source_ref"].strip():
            raise SourceError(f"source_ref 비어 있음: {post_id} ({post_ids_path.name})")
        rows.append(row)

    channels = {r["channel"] for r in rows}
    review_bodies: dict[str, str] = {}
    if CHANNEL_REVIEW in channels:
        review_bodies = _read_review_bodies(reviews_path)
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

        try:
            text = path.read_text(encoding="utf-8-sig")
        except UnicodeDecodeError:
            raise SourceError(f"UTF-8 로 읽을 수 없음: {path.name}") from None
        fence: str | None = None  # 열려 있는 코드 펜스의 시작 문자열
        fence_line = 0  # 펜스를 연 줄 번호
        for line_no, line in enumerate(text.splitlines(), start=1):
            if fence is not None:
                # 코드 펜스 안: 머리말로 보지 않고 조항 본문에만 넣는다
                close = FENCE_CLOSE.match(line)
                if close and close.group(1)[0] == fence[0] and len(close.group(1)) >= len(fence):
                    fence = None
                if current_id is not None:
                    buf.append(line)
                continue
            open_match = FENCE_OPEN.match(line)
            # 백틱 펜스의 정보 문자열에는 백틱이 없어야 펜스다
            if open_match and not (open_match.group(1)[0] == "`" and "`" in open_match.group(2)):
                fence, fence_line = open_match.group(1), line_no
                if current_id is not None:
                    buf.append(line)
                continue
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
        if fence is not None:
            raise SourceError(f"코드 펜스가 닫히지 않음: {path.name} {fence_line}번째 줄")
        flush()
    if not clauses:
        raise SourceError(f"조항이 없음: {manual_dir.name}")
    return clauses
