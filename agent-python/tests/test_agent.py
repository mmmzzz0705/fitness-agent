from app.agent import AGENT_LABELS, parse_route


def test_route_from_json():
    assert parse_route('{"agent": "analyst"}', "随便说点什么") == "analyst"
    assert parse_route('```json\n{"agent":"plan"}\n```', "帮我排计划") == "plan"


def test_route_fallback_keywords():
    assert parse_route("not json", "帮我制定一个 4 周训练计划") == "plan"
    assert parse_route("", "帮我复盘一下最近 30 天的训练") == "analyst"
    assert parse_route("", "今天还能吃多少热量") == "nutrition"
    assert parse_route("", "你好") == "coach"


def test_route_invalid_agent_falls_back():
    assert parse_route('{"agent": "unknown"}', "卧推怎么做") == "coach"
    assert set(AGENT_LABELS) == {"plan", "analyst", "nutrition", "coach", "chat"}
