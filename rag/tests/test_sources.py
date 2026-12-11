import csv
import pytest

from app.sources import SourceError, load_clause_docs, load_post_docs

HEADER = "post_id,channel,source_ref,package_id,lang\n"
SECRET = "비밀본문XYZ"


def test_post_docs_only_listed_in_order(sample_post_docs):
    ids = [d.post_id for d in sample_post_docs]
    assert ids == [f"R-0000{i}" for i in range(1, 9)] + [f"Q-00{i}" for i in range(1, 6)]
    assert "Q-006" not in ids
    assert all("이 행은 색인 목록에 없는" not in d.text for d in sample_post_docs)
    assert {d.package_id for d in sample_post_docs} == {"jp.cocone.livly", "jp.cocone.sweetdays"}
    assert sample_post_docs[0].text == "지역에 들어가면 계속 튕겨요"


def test_clause_docs(sample_clause_docs):
    ids = [c.clause_id for c in sample_clause_docs]
    assert ids == [f"bug-report#M-0{i}" for i in range(1, 8)]
    assert len(ids) >= 6
    assert all("데모용 가상 데이터" not in c.text for c in sample_clause_docs)
    assert sample_clause_docs[0].text.startswith("## M-01")
    assert all("참고 메모" not in c.text for c in sample_clause_docs)
    assert sample_clause_docs[-1].text.endswith("알린다.")


def write(tmp_path, name, content):
    p = tmp_path / name
    p.write_text(content, encoding="utf-8")
    return p


def run(tmp_path, post_ids, reviews=None, inquiries=None):
    p = write(tmp_path, "post-ids.csv", post_ids)
    r = write(tmp_path, "reviews.csv", reviews) if reviews is not None else tmp_path / "reviews.csv"
    q = write(tmp_path, "inquiries.jsonl", inquiries) if inquiries is not None else tmp_path / "inquiries.jsonl"
    return load_post_docs(p, r, q)


REV = f"id,body\nx1,{SECRET}\nx2,   \n"


def test_missing_column(tmp_path):
    with pytest.raises(SourceError, match="필수 열"):
        run(tmp_path, "post_id,channel\nR-1,REVIEW\n")


def test_duplicate_id(tmp_path):
    with pytest.raises(SourceError, match="중복"):
        run(tmp_path, HEADER + "R-1,REVIEW,x1,p,ko\nR-1,REVIEW,x1,p,ko\n", REV)


def test_unknown_channel(tmp_path):
    with pytest.raises(SourceError, match="channel"):
        run(tmp_path, HEADER + "R-1,CHAT,x1,p,ko\n", REV)


def test_body_not_found(tmp_path):
    with pytest.raises(SourceError, match="R-1"):
        run(tmp_path, HEADER + "R-1,REVIEW,nope,p,ko\n", REV)


def test_blank_body(tmp_path):
    with pytest.raises(SourceError, match="비어"):
        run(tmp_path, HEADER + "R-1,REVIEW,x2,p,ko\n", REV)


def test_empty_package(tmp_path):
    with pytest.raises(SourceError, match="package_id"):
        run(tmp_path, HEADER + "R-1,REVIEW,x1,,ko\n", REV)


def test_missing_files(tmp_path):
    with pytest.raises(SourceError, match="파일 없음"):
        load_post_docs(tmp_path / "none.csv", tmp_path / "a", tmp_path / "b")
    with pytest.raises(SourceError, match="파일 없음"):
        run(tmp_path, HEADER + "R-1,REVIEW,x1,p,ko\n")


def test_bad_jsonl_line_number_only(tmp_path):
    bad = '{"id": "Q-1", "body": "ok"}\n' + SECRET + " not json\n"
    with pytest.raises(SourceError, match="2번째") as exc:
        run(tmp_path, HEADER + "Q-1,INQUIRY,Q-1,p,ko\n", inquiries=bad)
    assert SECRET not in str(exc.value)


def test_optional_files(tmp_path):
    docs = run(tmp_path, HEADER + "R-1,REVIEW,x1,p,ko\n", REV)
    assert docs[0].text == SECRET
    docs = run(tmp_path, HEADER + 'Q-1,INQUIRY,Q-1,p,ko\n', inquiries='{"id":"Q-1","body":"hi"}\n')
    assert docs[0].text == "hi"


def test_error_messages_have_no_body(tmp_path):
    with pytest.raises(SourceError) as exc:
        run(tmp_path, HEADER + "R-1,REVIEW,x1,p,ko\nR-1,REVIEW,x1,p,ko\n", REV)
    assert SECRET not in str(exc.value)


def test_clause_errors(tmp_path):
    with pytest.raises(SourceError, match="폴더"):
        load_clause_docs(tmp_path / "nope")
    with pytest.raises(SourceError, match="조항"):
        load_clause_docs(tmp_path)
    d = tmp_path / "m"
    d.mkdir()
    write(d, "a.md", "## M-01 x\nt\n## M-01 y\nt\n")
    with pytest.raises(SourceError, match="중복"):
        load_clause_docs(d)


# ---- 실제 reviews.csv 형식 회귀 ----

def test_real_format_reviews_csv(tmp_path):
    body = '첫 줄, 쉼표 포함\n둘째 줄 "큰따옴표" 있음'
    reply = "개발사 답변 첫 줄\n둘째 줄"
    path = tmp_path / "reviews.csv"
    with path.open("w", encoding="utf-8-sig", newline="") as f:
        w = csv.writer(f, lineterminator="\r\n")
        w.writerow(["app", "store", "lang", "id", "date", "rating", "version", "body", "dev_reply"])
        w.writerow(["livly", "GP", "ko", "x1", "2026-11-20", "1", "1.0.0", body, reply])
        w.writerow(["livly", "GP", "ko", "x2", "2026-11-21", "2", "1.0.0", "두 번째 글", ""])
    p = write(tmp_path, "post-ids.csv", HEADER + "R-1,REVIEW,x1,p,ko\nR-2,REVIEW,x2,p,ko\n")
    docs = load_post_docs(p, path, tmp_path / "none.jsonl")
    assert docs[0].text == body
    assert docs[1].text == "두 번째 글"


# ---- A1: 열 개수 부족, 필수 값 비어 있음 ----

def test_short_row_post_ids(tmp_path):
    with pytest.raises(SourceError, match="열 개수 부족: post-ids.csv 2번째 줄") as exc:
        run(tmp_path, HEADER + "R-1,REVIEW\n", REV)
    assert SECRET not in str(exc.value)


def test_short_row_reviews(tmp_path):
    with pytest.raises(SourceError, match="열 개수 부족"):
        run(tmp_path, HEADER + "R-1,REVIEW,x1,p,ko\n", "id,body\nx1\n")


@pytest.mark.parametrize(
    "row,match",
    [
        (",REVIEW,x1,p,ko", "post_id"),
        ("R-1,,x1,p,ko", "channel"),
        ("R-1,REVIEW,,p,ko", "source_ref"),
        ("R-1,REVIEW,x1,  ,ko", "package_id"),
    ],
)
def test_required_values_empty(tmp_path, row, match):
    with pytest.raises(SourceError, match=match):
        run(tmp_path, HEADER + row + "\n", REV)


# ---- A2: inquiries.jsonl 값 형식 ----

@pytest.mark.parametrize(
    "line",
    [
        '{"id": 5, "body": "' + SECRET + '"}',
        '{"id": null, "body": "' + SECRET + '"}',
        '{"id": "Q-1", "body": 7}',
        '{"id": "Q-1", "body": null}',
        '{"id": "Q-1", "body": ["' + SECRET + '"]}',
        '["' + SECRET + '"]',
        "42",
    ],
)
def test_jsonl_bad_types(tmp_path, line):
    with pytest.raises(SourceError, match="1번째") as exc:
        run(tmp_path, HEADER + "Q-1,INQUIRY,Q-1,p,ko\n", inquiries=line + "\n")
    assert SECRET not in str(exc.value)


# ---- A3: id 중복 ----

def test_duplicate_review_id_even_if_unlisted(tmp_path):
    reviews = f"id,body\nx1,{SECRET}\nx9,다른 글\nx9,또 다른 글\n"
    with pytest.raises(SourceError, match="리뷰 id 중복: reviews.csv 4번째 줄") as exc:
        run(tmp_path, HEADER + "R-1,REVIEW,x1,p,ko\n", reviews)
    assert SECRET not in str(exc.value)


def test_duplicate_inquiry_id_even_if_unlisted(tmp_path):
    jl = '{"id":"Q-1","body":"a"}\n{"id":"Q-9","body":"b"}\n{"id":"Q-9","body":"c"}\n'
    with pytest.raises(SourceError, match="문의 id 중복: inquiries.jsonl 3번째 줄"):
        run(tmp_path, HEADER + "Q-1,INQUIRY,Q-1,p,ko\n", inquiries=jl)


def test_reviews_missing_columns(tmp_path):
    with pytest.raises(SourceError, match="필수 열"):
        run(tmp_path, HEADER + "R-1,REVIEW,x1,p,ko\n", "id,text\nx1,hi\n")
    with pytest.raises(SourceError, match="필수 열"):
        run(tmp_path, HEADER + "R-1,REVIEW,x1,p,ko\n", "name,body\nx1,hi\n")


# ---- A4: 조항 나누기 ----

def _clauses(tmp_path, md):
    d = tmp_path / "m"
    d.mkdir(exist_ok=True)
    write(d, "a.md", md)
    return load_clause_docs(d)


def test_clause_ends_at_any_heading_level(tmp_path):
    clauses = _clauses(tmp_path, "## M-01 a\n본문1\n### 소제목\n제외됨\n# 최상위\n제외2\n## M-02 b\n본문2\n")
    assert [c.clause_id for c in clauses] == ["a#M-01", "a#M-02"]
    assert clauses[0].text == "## M-01 a\n본문1"
    assert "제외" not in clauses[1].text


def test_clause_non_m_heading_only_ends_previous(tmp_path):
    clauses = _clauses(tmp_path, "## M-01 a\n본문1\n## 참고\n메모\n")
    assert [c.clause_id for c in clauses] == ["a#M-01"]
    assert "메모" not in clauses[0].text


@pytest.mark.parametrize("fence", ["```", "~~~"])
def test_clause_fence_hides_headings(tmp_path, fence):
    md = f"## M-01 a\n앞\n{fence}\n## M-02 가짜\n# 주석\n{fence}\n뒤\n## M-03 c\n끝\n"
    clauses = _clauses(tmp_path, md)
    assert [c.clause_id for c in clauses] == ["a#M-01", "a#M-03"]
    assert "## M-02 가짜" in clauses[0].text
    assert clauses[0].text.endswith("뒤")


# ---- 깨진 원본: 메시지에 원본 값(본문 조각)이 없어야 한다 ----

FRAG = "본문조각ABC"


def test_broken_reviews_row_message_has_no_fragment(tmp_path):
    # 따옴표 밖으로 샌 줄바꿈 때문에 본문 조각이 id 자리에 온 행(열 개수 부족)
    reviews = f"id,body\nx1,첫 글\n{FRAG}\n"
    with pytest.raises(SourceError, match="열 개수 부족: reviews.csv 3번째 줄") as exc:
        run(tmp_path, HEADER + "R-1,REVIEW,x1,p,ko\n", reviews)
    assert FRAG not in str(exc.value)


def test_duplicate_review_id_that_looks_like_body(tmp_path):
    reviews = f"id,body\n{FRAG},가\n{FRAG},나\n"
    with pytest.raises(SourceError, match="리뷰 id 중복: reviews.csv 3번째 줄") as exc:
        run(tmp_path, HEADER + f"R-1,REVIEW,{FRAG},p,ko\n", reviews)
    assert FRAG not in str(exc.value)


@pytest.mark.parametrize(
    "jl",
    [
        f'{{"id":"{FRAG}","body":"a"}}\n{{"id":"{FRAG}","body":"b"}}\n',
        f'{{"id":"{FRAG}","body":7}}\n',
        f'{FRAG} {{깨짐\n',
    ],
)
def test_broken_jsonl_message_has_no_fragment(tmp_path, jl):
    with pytest.raises(SourceError, match="번째 줄") as exc:
        run(tmp_path, HEADER + "Q-1,INQUIRY,Q-1,p,ko\n", inquiries=jl)
    assert FRAG not in str(exc.value)


# ---- csv.Error, 인코딩 ----

def test_csv_error_wrapped_without_values(tmp_path):
    old = csv.field_size_limit(50)  # 아주 긴 칸을 만들지 않고 csv.Error 를 낸다
    try:
        reviews = f"id,body\nx1,{FRAG * 30}\n"
        with pytest.raises(SourceError, match="CSV 형식 오류: reviews.csv") as exc:
            run(tmp_path, HEADER + "R-1,REVIEW,x1,p,ko\n", reviews)
    finally:
        csv.field_size_limit(old)
    assert FRAG not in str(exc.value)
    assert exc.value.__suppress_context__


def test_invalid_utf8_wrapped(tmp_path):
    (tmp_path / "post-ids.csv").write_text(HEADER + "R-1,REVIEW,x1,p,ko\n", encoding="utf-8")
    (tmp_path / "reviews.csv").write_bytes(b"id,body\nx1,\xff\xfe\x80\n")
    with pytest.raises(SourceError, match="UTF-8 로 읽을 수 없음: reviews.csv"):
        load_post_docs(tmp_path / "post-ids.csv", tmp_path / "reviews.csv", tmp_path / "q.jsonl")
    (tmp_path / "inquiries.jsonl").write_bytes(b'{"id":"Q-1","body":"\xff"}\n')
    with pytest.raises(SourceError, match="UTF-8 로 읽을 수 없음: inquiries.jsonl"):
        run(tmp_path, HEADER + "Q-1,INQUIRY,Q-1,p,ko\n")


# ---- 조항 나누기 보강 ----

def test_fence_closes_only_on_bare_line(tmp_path):
    # ```python 은 닫는 펜스가 아니므로 M-02 는 아직 펜스 안이고, 그다음 ``` 줄에서 닫힌다
    md = "## M-01 a\n```\n```python\n## M-02 가짜\n```\n뒤\n## M-03 c\n끝\n"
    clauses = _clauses(tmp_path, md)
    assert [c.clause_id for c in clauses] == ["a#M-01", "a#M-03"]
    assert "## M-02 가짜" in clauses[0].text


def test_fence_needs_same_char_and_enough_length(tmp_path):
    md = "## M-01 a\n````\n```\n~~~~\n## M-02 가짜\n````\n## M-03 c\n끝\n"
    clauses = _clauses(tmp_path, md)
    assert [c.clause_id for c in clauses] == ["a#M-01", "a#M-03"]


def test_unclosed_fence_is_error(tmp_path):
    with pytest.raises(SourceError, match="코드 펜스가 닫히지 않음: a.md 3번째 줄"):
        _clauses(tmp_path, "## M-01 a\n본문\n```\n## M-02 가짜\n")


def test_heading_allows_up_to_three_leading_spaces(tmp_path):
    clauses = _clauses(tmp_path, "   ## M-01 a\n본문\n  ### 소제목\n제외\n    ## M-02 코드\n")
    assert [c.clause_id for c in clauses] == ["a#M-01"]
    assert "제외" not in clauses[0].text
