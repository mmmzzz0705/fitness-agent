"""Agent 自有表（agent_conversation / agent_message / llm_call_log）的 MySQL 访问。"""
import json
from typing import Any

import pymysql

from .config import settings


def _conn():
    return pymysql.connect(
        host=settings.mysql_host,
        port=settings.mysql_port,
        user=settings.mysql_user,
        password=settings.mysql_password,
        database=settings.mysql_db,
        charset="utf8mb4",
        cursorclass=pymysql.cursors.DictCursor,
        autocommit=True,
    )


def _dt(v: Any) -> Any:
    return v.isoformat() if hasattr(v, "isoformat") else v


def create_conversation(user_id: int, title: str) -> int:
    with _conn() as conn, conn.cursor() as cur:
        cur.execute("INSERT INTO agent_conversation (user_id, title) VALUES (%s, %s)", (user_id, title))
        return cur.lastrowid


def get_conversation(conv_id: int) -> dict | None:
    with _conn() as conn, conn.cursor() as cur:
        cur.execute("SELECT * FROM agent_conversation WHERE id = %s", (conv_id,))
        return cur.fetchone()


def list_conversations(user_id: int) -> list[dict]:
    with _conn() as conn, conn.cursor() as cur:
        cur.execute(
            "SELECT id, title, created_at, updated_at FROM agent_conversation "
            "WHERE user_id = %s ORDER BY updated_at DESC LIMIT 50",
            (user_id,),
        )
        rows = cur.fetchall()
    return [{**r, "created_at": _dt(r["created_at"]), "updated_at": _dt(r["updated_at"])} for r in rows]


def list_messages(conv_id: int, user_id: int) -> list[dict]:
    with _conn() as conn, conn.cursor() as cur:
        cur.execute("SELECT id FROM agent_conversation WHERE id = %s AND user_id = %s", (conv_id, user_id))
        if not cur.fetchone():
            return []
        cur.execute(
            "SELECT id, role, content, agent_name, tool_calls, created_at FROM agent_message "
            "WHERE conversation_id = %s ORDER BY id ASC",
            (conv_id,),
        )
        rows = cur.fetchall()
    out = []
    for r in rows:
        r["tool_calls"] = json.loads(r["tool_calls"]) if r["tool_calls"] else None
        r["created_at"] = _dt(r["created_at"])
        out.append(r)
    return out


def add_message(conv_id: int, role: str, content: str, agent_name: str | None = None,
                tool_calls: list | None = None, tokens_in: int | None = None,
                tokens_out: int | None = None) -> int:
    with _conn() as conn, conn.cursor() as cur:
        cur.execute(
            "INSERT INTO agent_message (conversation_id, role, content, agent_name, tool_calls, tokens_in, tokens_out) "
            "VALUES (%s, %s, %s, %s, %s, %s, %s)",
            (conv_id, role, content, agent_name,
             json.dumps(tool_calls, ensure_ascii=False) if tool_calls else None,
             tokens_in, tokens_out),
        )
        return cur.lastrowid


def touch_conversation(conv_id: int) -> None:
    with _conn() as conn, conn.cursor() as cur:
        cur.execute("UPDATE agent_conversation SET updated_at = CURRENT_TIMESTAMP WHERE id = %s", (conv_id,))


def rename_conversation(conv_id: int, user_id: int, title: str) -> bool:
    with _conn() as conn, conn.cursor() as cur:
        cur.execute("UPDATE agent_conversation SET title = %s WHERE id = %s AND user_id = %s",
                    (title[:100], conv_id, user_id))
        return cur.rowcount > 0


def delete_memory_row(user_id: int, memory_id: int) -> bool:
    with _conn() as conn, conn.cursor() as cur:
        cur.execute("DELETE FROM agent_memory WHERE id = %s AND user_id = %s", (memory_id, user_id))
        return cur.rowcount > 0


def clear_memory_rows(user_id: int) -> None:
    with _conn() as conn, conn.cursor() as cur:
        cur.execute("DELETE FROM agent_memory WHERE user_id = %s", (user_id,))


def delete_conversation(conv_id: int, user_id: int) -> None:
    with _conn() as conn, conn.cursor() as cur:
        cur.execute("DELETE FROM agent_message WHERE conversation_id = %s AND conversation_id IN "
                    "(SELECT id FROM agent_conversation WHERE id = %s AND user_id = %s)",
                    (conv_id, conv_id, user_id))
        cur.execute("DELETE FROM agent_conversation WHERE id = %s AND user_id = %s", (conv_id, user_id))


def list_memories(user_id: int, limit: int = 10) -> list[dict]:
    with _conn() as conn, conn.cursor() as cur:
        cur.execute(
            "SELECT id, memory_type, content, importance, created_at FROM agent_memory "
            "WHERE user_id = %s ORDER BY importance DESC, id DESC LIMIT %s",
            (user_id, limit),
        )
        rows = list(cur.fetchall())
    for r in rows:
        r["created_at"] = _dt(r.get("created_at"))
    return rows


def add_memory_row(user_id: int, memory_type: str, content: str, importance: int = 3,
                   source_message_id: int | None = None) -> bool:
    with _conn() as conn, conn.cursor() as cur:
        cur.execute("SELECT id FROM agent_memory WHERE user_id = %s AND content = %s LIMIT 1",
                    (user_id, content))
        if cur.fetchone():
            return False
        cur.execute(
            "INSERT INTO agent_memory (user_id, memory_type, content, importance, source_message_id) "
            "VALUES (%s, %s, %s, %s, %s)",
            (user_id, memory_type, content[:500], importance, source_message_id),
        )
        return True


def log_llm(user_id: int, conversation_id: int | None, agent_name: str, model: str,
            tokens_in: int, tokens_out: int, latency_ms: int, tool_calls: list | None,
            success: bool = True, error_msg: str | None = None) -> None:
    with _conn() as conn, conn.cursor() as cur:
        cur.execute(
            "INSERT INTO llm_call_log (user_id, conversation_id, agent_name, model, prompt_tokens, "
            "completion_tokens, latency_ms, tool_calls, success, error_msg) VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s,%s)",
            (user_id, conversation_id, agent_name, model, tokens_in, tokens_out, latency_ms,
             json.dumps(tool_calls, ensure_ascii=False) if tool_calls else None,
             1 if success else 0, (error_msg or "")[:500] or None),
        )
