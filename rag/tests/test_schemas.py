import pytest
from pydantic import ValidationError

from app.schemas import ManualSearchRequest, PostSearchRequest


def post(**kw):
    base = {"text": "a", "package_id": "p", "top_k": 8}
    base.update(kw)
    return PostSearchRequest(**base)


def test_text_boundaries():
    assert post(text="a")
    assert post(text="a" * 4000)
    for bad in ("", "a" * 4001, "   \n"):
        with pytest.raises(ValidationError):
            post(text=bad)


@pytest.mark.parametrize("value", [1, 50])
def test_top_k_ok(value):
    assert post(top_k=value).top_k == value


@pytest.mark.parametrize("value", [0, 51, "8", 8.5, True, None])
def test_top_k_bad(value):
    with pytest.raises(ValidationError):
        post(top_k=value)


def test_exclude_default_and_package_required():
    assert post().exclude_post_ids == []
    with pytest.raises(ValidationError):
        post(package_id="")
    with pytest.raises(ValidationError):
        PostSearchRequest(text="a", top_k=3)


def test_exclude_null_is_empty_and_items_must_be_strings():
    assert post(exclude_post_ids=None).exclude_post_ids == []
    assert post(exclude_post_ids=["Q-001"]).exclude_post_ids == ["Q-001"]
    for bad in ([1], ["a", None], "Q-001", {"a": 1}):
        with pytest.raises(ValidationError):
            post(exclude_post_ids=bad)


def test_manual_request():
    assert ManualSearchRequest(query="q", top_k=6)
    for kw in ({"query": " ", "top_k": 6}, {"query": "q", "top_k": 0}, {"query": "q"}):
        with pytest.raises(ValidationError):
            ManualSearchRequest(**kw)
