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
