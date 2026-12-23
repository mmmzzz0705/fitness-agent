from app.agent import _is_protocol_error, parse_route
from app.memory import _redundant, format_profile
from app.tools import _compact_exercises, _split_multi


def test_protocol_error_detection():
    assert _is_protocol_error(Exception(
        "Error code: 400 - An assistant message with 'tool_calls' must be followed by tool messages"))
    assert not _is_protocol_error(Exception("Error code: 401 - invalid api key"))


def test_parse_route_fallback_p0_keywords():
    assert parse_route("", "帮我制定一个计划") == "plan"
    assert parse_route("", "把计划改成 3 天") == "plan"
    assert parse_route("", "最近练得怎么样") == "analyst"
    assert parse_route("", "卧推 60kg 做了 3 组 10 次") == "coach"


def test_compact_exercises_is_compact():
    rows = [
        {"id": 1, "name": "哑铃卧推", "bodyPart": "胸", "subMuscle": "中胸", "equipment": "哑铃",
         "imageUrl": "http://x/y.gif", "nameEn": "Dumbbell Bench Press"},
        {"id": 2, "name": "杠铃卧推", "bodyPart": "胸", "subMuscle": "中胸", "equipment": "杠铃"},
    ]
    text = _compact_exercises(rows)
    assert "1 | 哑铃卧推 | 胸/中胸 | 哑铃" in text
    assert "imageUrl" not in text
    assert "nameEn" not in text
    assert len(text) < 500


def test_compact_exercises_empty():
    assert "未找到" in _compact_exercises([])


def test_split_multi_handles_cn_separators():
    assert _split_multi("胸，背、肩 手臂") == ["胸", "背", "肩", "手臂"]


def test_format_profile_includes_diet_targets():
    text = format_profile({
        "goal": "增肌", "dailyCalories": 2400, "proteinG": 160, "carbsG": 280, "fatG": 70,
        "birthYear": 1998,
    })
    assert "每日热量目标 kcal：2400" in text
    assert "每日蛋白目标 g：160" in text
    assert "每日碳水目标 g：280" in text
    assert "每日脂肪目标 g：70" in text
    assert "1998" in text


def test_redundant_facts_filtered_when_profile_authoritative():
    profile = {"goal": "增肌", "equipment": "哑铃、杠铃、健身房", "weeklyFrequency": 4, "injuries": "左膝旧伤"}
    assert _redundant({"memory_type": "GOAL", "content": "用户的目标是增肌"}, profile)
    assert _redundant({"memory_type": "FACT", "content": "用户家里只有哑铃这一种器械"}, profile)
    assert _redundant({"memory_type": "FACT", "content": "用户每周能训练 4 次"}, profile)
    assert not _redundant({"memory_type": "PREFERENCE", "content": "用户习惯在早上训练"}, profile)
