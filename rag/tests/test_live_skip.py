from app.config import Settings
from tests.test_live_checks import live_skip_reason


def test_live_skip_제공자별():
    assert live_skip_reason(Settings(_env_file=None, embedding_provider="fake", openai_api_key="k"))
    assert live_skip_reason(Settings(_env_file=None, embedding_provider="openai"))
    assert live_skip_reason(Settings(_env_file=None, embedding_provider="openai", openai_api_key="k")) is None
    assert live_skip_reason(Settings(_env_file=None, embedding_provider="local")) is None
