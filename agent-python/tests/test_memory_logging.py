"""memory.py 异常分类处理回归测试：可降级失败记 warning 并继续，整体失败记 exception。"""
import asyncio
import json
import logging

from app import memory


class _FakeResp:
    def __init__(self, content):
        self.content = content


class _FakeLLM:
    def __init__(self, content):
        self._content = content

    async def ainvoke(self, messages):
        return _FakeResp(self._content)


def _patch_llm(monkeypatch, content):
    monkeypatch.setattr(memory, "ChatOpenAI", lambda **kwargs: _FakeLLM(content))


def _raise(exc):
    def _inner(*args, **kwargs):
        raise exc
    return _inner


def test_get_profile_logs_warning_and_falls_back(monkeypatch, caplog):
    monkeypatch.setattr(memory.spring_client, "get", _raise(RuntimeError("spring down")))

    with caplog.at_level(logging.WARNING, logger="app.memory"):
        assert memory.get_profile(7) == {}

    assert "load profile failed" in caplog.text
    assert "user_id=7" in caplog.text
    assert "RuntimeError: spring down" in caplog.text


def test_retrieve_memories_degrades_when_fact_store_fails(monkeypatch, caplog):
    monkeypatch.setattr(memory.db, "list_memories", _raise(RuntimeError("mysql down")))
    monkeypatch.setattr(memory.rag, "search_user_memories", lambda *a, **k: ["用户偏好早上训练"])

    with caplog.at_level(logging.WARNING, logger="app.memory"):
        out = memory.retrieve_memories(7, "query", {})

    assert out == ["[摘要] 用户偏好早上训练"]
    assert "load fact memories failed" in caplog.text
    assert "user_id=7" in caplog.text


def test_retrieve_memories_degrades_when_semantic_store_fails(monkeypatch, caplog):
    monkeypatch.setattr(memory.db, "list_memories", lambda *a, **k: [
        {"memory_type": "PREFERENCE", "content": "用户习惯晚上训练"},
    ])
    monkeypatch.setattr(memory.rag, "search_user_memories", _raise(RuntimeError("qdrant down")))

    with caplog.at_level(logging.WARNING, logger="app.memory"):
        out = memory.retrieve_memories(7, "query", {})

    assert out == ["[PREFERENCE] 用户习惯晚上训练"]
    assert "search semantic memories failed" in caplog.text
    assert "user_id=7" in caplog.text


def test_retrieve_memories_logs_each_failure(monkeypatch, caplog):
    monkeypatch.setattr(memory.db, "list_memories", _raise(RuntimeError("mysql down")))
    monkeypatch.setattr(memory.rag, "search_user_memories", _raise(RuntimeError("qdrant down")))

    with caplog.at_level(logging.WARNING, logger="app.memory"):
        assert memory.retrieve_memories(7, "query", {}) == []

    messages = [r.getMessage() for r in caplog.records]
    assert any("load fact memories failed" in m for m in messages)
    assert any("search semantic memories failed" in m for m in messages)


def test_format_profile_tolerates_invalid_birth_year(caplog):
    with caplog.at_level(logging.DEBUG, logger="app.memory"):
        text = memory.format_profile({"birthYear": "未知"})

    assert "- 出生年份：未知" in text
    assert "invalid birthYear" in caplog.text


def test_extract_and_store_skips_non_json_output(monkeypatch, caplog):
    _patch_llm(monkeypatch, "抱歉，我无法输出 JSON")
    monkeypatch.setattr(memory, "get_profile", lambda uid: {})
    monkeypatch.setattr(memory.db, "list_memories", lambda uid, n: [])

    with caplog.at_level(logging.WARNING, logger="app.memory"):
        asyncio.run(memory.extract_and_store(7, 3, "你好", "你好"))

    assert "no JSON object" in caplog.text
    assert "user_id=7" in caplog.text
    assert "conv_id=3" in caplog.text


def test_extract_and_store_skips_invalid_json(monkeypatch, caplog):
    _patch_llm(monkeypatch, "{not valid json}")
    monkeypatch.setattr(memory, "get_profile", lambda uid: {})
    monkeypatch.setattr(memory.db, "list_memories", lambda uid, n: [])

    with caplog.at_level(logging.WARNING, logger="app.memory"):
        asyncio.run(memory.extract_and_store(7, 3, "你好", "你好"))

    assert "invalid JSON" in caplog.text
    assert "user_id=7" in caplog.text


def test_extract_and_store_continues_after_partial_failures(monkeypatch, caplog):
    payload = {
        "facts": [{"type": "PREFERENCE", "content": "用户喜欢早上训练", "importance": 4}],
        "remove_fact_ids": [11],
        "profile_updates": {"goal": "增肌"},
        "summary": "用户决定增肌并改为早上训练",
    }
    _patch_llm(monkeypatch, json.dumps(payload, ensure_ascii=False))
    monkeypatch.setattr(memory, "get_profile", lambda uid: {})
    monkeypatch.setattr(memory.db, "list_memories", lambda uid, n: [])

    calls = []

    def fail_remove(uid, fid):
        calls.append(("remove", fid))
        raise RuntimeError("row locked")

    def ok_add(uid, mtype, content, importance, message_id):
        calls.append(("add", content))

    def ok_update(uid, updates):
        calls.append(("update", tuple(sorted(updates))))

    def ok_summary(uid, summary):
        calls.append(("summary", summary))

    monkeypatch.setattr(memory.db, "delete_memory_row", fail_remove)
    monkeypatch.setattr(memory.db, "add_memory_row", ok_add)
    monkeypatch.setattr(memory, "update_profile", ok_update)
    monkeypatch.setattr(memory.rag, "add_user_memory", ok_summary)

    with caplog.at_level(logging.WARNING, logger="app.memory"):
        asyncio.run(memory.extract_and_store(7, 3, "我改早上练了", "好的", 99))

    assert ("remove", 11) in calls
    assert ("add", "用户喜欢早上训练") in calls
    assert ("update", ("goal",)) in calls
    assert ("summary", "用户决定增肌并改为早上训练") in calls
    assert "remove fact failed" in caplog.text
    assert "fact_id=11" in caplog.text


def test_extract_and_store_logs_summary_failure_without_aborting(monkeypatch, caplog):
    payload = {
        "facts": [{"type": "FACT", "content": "用户每周三休息", "importance": 2}],
        "summary": "用户提到周三休息",
    }
    _patch_llm(monkeypatch, json.dumps(payload, ensure_ascii=False))
    monkeypatch.setattr(memory, "get_profile", lambda uid: {})
    monkeypatch.setattr(memory.db, "list_memories", lambda uid, n: [])
    saved = []
    monkeypatch.setattr(memory.db, "add_memory_row",
                        lambda uid, mtype, content, imp, mid: saved.append(content))
    monkeypatch.setattr(memory.rag, "add_user_memory", _raise(RuntimeError("qdrant down")))

    with caplog.at_level(logging.WARNING, logger="app.memory"):
        asyncio.run(memory.extract_and_store(7, 3, "周三休息", "好的"))

    assert saved == ["用户每周三休息"]
    assert "save semantic memory failed" in caplog.text
    assert "user_id=7" in caplog.text


def test_extract_and_store_logs_top_level_failure(monkeypatch, caplog):
    _patch_llm(monkeypatch, "{}")
    monkeypatch.setattr(memory, "get_profile", lambda uid: {})
    monkeypatch.setattr(memory.db, "list_memories", _raise(RuntimeError("db unreachable")))

    with caplog.at_level(logging.ERROR, logger="app.memory"):
        asyncio.run(memory.extract_and_store(7, 3, "hi", "hi"))

    errors = [r for r in caplog.records if r.levelno == logging.ERROR]
    assert len(errors) == 1
    assert "memory extract failed" in errors[0].getMessage()
    assert "user_id=7" in errors[0].getMessage()
    assert "conv_id=3" in errors[0].getMessage()
    assert errors[0].exc_info is not None
