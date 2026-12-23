import asyncio
import hmac
import json
import time
import traceback
from typing import Any

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import StreamingResponse
from langchain_core.messages import AIMessage, HumanMessage
from pydantic import BaseModel, Field

from . import db, memory, rag
from .agent import AGENT_LABELS, route_agent, stream_agent
from .config import settings

# 内部服务：关闭公开 API 文档，减少信息暴露
app = FastAPI(title="Fitness Agent Service", version="0.5.1", docs_url=None, redoc_url=None, openapi_url=None)

_bg_tasks: set[asyncio.Task] = set()


class ChatRequest(BaseModel):
    user_id: int = Field(gt=0)
    conversation_id: int | None = Field(default=None, gt=0)
    message: str = Field(min_length=1, max_length=2000)


def check_token(request: Request) -> None:
    provided = request.headers.get("X-Internal-Token") or ""
    if not hmac.compare_digest(provided, settings.internal_token or ""):
        raise HTTPException(status_code=401, detail="invalid internal token")


@app.middleware("http")
async def security_headers(request: Request, call_next):
    resp = await call_next(request)
    resp.headers["X-Content-Type-Options"] = "nosniff"
    resp.headers["X-Frame-Options"] = "DENY"
    return resp


def sse(event: str, data: dict) -> str:
    return f"event: {event}\ndata: {json.dumps(data, ensure_ascii=False)}\n\n"


def _text_of(content: Any) -> str:
    if isinstance(content, str):
        return content
    if isinstance(content, list):
        parts = []
        for block in content:
            if isinstance(block, dict) and block.get("type") == "text":
                parts.append(block.get("text", ""))
            elif isinstance(block, str):
                parts.append(block)
        return "".join(parts)
    return ""


@app.get("/health")
def health():
    return {"status": "ok", "service": "agent-python"}


@app.get("/conversations")
def conversations(user_id: int, request: Request):
    check_token(request)
    return db.list_conversations(user_id)


@app.get("/conversations/{conv_id}/messages")
def messages(conv_id: int, user_id: int, request: Request):
    check_token(request)
    return db.list_messages(conv_id, user_id)


@app.delete("/conversations/{conv_id}")
def delete_conversation(conv_id: int, user_id: int, request: Request):
    check_token(request)
    db.delete_conversation(conv_id, user_id)
    return {"ok": True}


class RenameRequest(BaseModel):
    title: str = Field(max_length=100)


@app.put("/conversations/{conv_id}")
def rename_conversation(conv_id: int, user_id: int, req: RenameRequest, request: Request):
    check_token(request)
    ok = db.rename_conversation(conv_id, user_id, req.title.strip() or "新会话")
    return {"ok": ok}


@app.get("/memories")
def memories(user_id: int, request: Request):
    check_token(request)
    return {
        "facts": db.list_memories(user_id, 50),
        "semantic": rag.list_user_memories(user_id, 50),
    }


@app.delete("/memories/fact/{memory_id}")
def delete_fact(memory_id: int, user_id: int, request: Request):
    check_token(request)
    return {"ok": db.delete_memory_row(user_id, memory_id)}


@app.delete("/memories/semantic/{point_id}")
def delete_semantic(point_id: str, user_id: int, request: Request):
    check_token(request)
    rag.delete_user_memory(user_id, point_id)
    return {"ok": True}


@app.delete("/memories")
def clear_memories(user_id: int, request: Request):
    check_token(request)
    db.clear_memory_rows(user_id)
    rag.clear_user_memories(user_id)
    return {"ok": True}


@app.post("/chat")
async def chat(req: ChatRequest, request: Request):
    check_token(request)
    if not req.message or not req.message.strip():
        raise HTTPException(status_code=400, detail="message is empty")

    conv_id = req.conversation_id
    if not conv_id:
        conv_id = await asyncio.to_thread(db.create_conversation, req.user_id, req.message.strip()[:30] or "新会话")
    else:
        conv = await asyncio.to_thread(db.get_conversation, conv_id)
        if not conv or conv["user_id"] != req.user_id:
            raise HTTPException(status_code=404, detail="conversation not found")

    await asyncio.to_thread(db.add_message, conv_id, "USER", req.message)
    history = await asyncio.to_thread(db.list_messages, conv_id, req.user_id)
    lc_messages = [
        HumanMessage(content=m["content"] or "") if m["role"] == "USER" else AIMessage(content=m["content"] or "")
        for m in history
        if m["role"] in ("USER", "ASSISTANT") and m["content"]
    ]
    # 控制上下文成本：只带最近 12 条消息（约 6 轮），更早的由长期记忆（画像/事实/语义摘要）承载
    MAX_HISTORY_MESSAGES = 12
    if len(lc_messages) > MAX_HISTORY_MESSAGES:
        lc_messages = lc_messages[-MAX_HISTORY_MESSAGES:]

    # 路由参考最近几轮上下文（不含刚写入的当前消息）
    prev = lc_messages[:-1][-4:]
    history_text = "\n".join(
        f"{'用户' if isinstance(m, HumanMessage) else '助手'}：{str(m.content)[:200]}" for m in prev
    )

    # 加载长期记忆：结构化画像 + 事实记忆 + 语义记忆检索
    profile = await asyncio.to_thread(memory.get_profile, req.user_id)
    memories = await asyncio.to_thread(memory.retrieve_memories, req.user_id, req.message, profile)

    async def event_gen():
        started = time.time()
        tokens_in = 0
        tokens_out = 0
        tool_calls: list[dict] = []
        artifacts: list[dict] = []
        final_text = ""
        current_agent = "coach"
        try:
            current_agent = await route_agent(req.message, history_text)
            yield sse("agent", {"agent": current_agent, "label": AGENT_LABELS[current_agent]})

            async for ev, data in stream_agent(current_agent, req.user_id, lc_messages, profile, memories):
                if ev == "final":
                    final_text = data.get("text") or ""
                    tool_calls = data.get("tool_calls") or []
                    artifacts = data.get("artifacts") or []
                    tokens_in = data.get("tokens_in") or 0
                    tokens_out = data.get("tokens_out") or 0
                else:
                    yield sse(ev, data)

            if not final_text:
                final_text = "（没有返回内容）"
                yield sse("token", {"content": final_text})

            await asyncio.to_thread(db.touch_conversation, conv_id)
            msg_id = await asyncio.to_thread(
                db.add_message, conv_id, "ASSISTANT", final_text, current_agent,
                tool_calls or None, tokens_in, tokens_out,
            )
            await asyncio.to_thread(
                db.log_llm, req.user_id, conv_id, current_agent, settings.llm_model,
                tokens_in, tokens_out, int((time.time() - started) * 1000), tool_calls or None,
            )
            yield sse("done", {
                "conversationId": conv_id,
                "messageId": msg_id,
                "agent": current_agent,
                "label": AGENT_LABELS[current_agent],
                "tokensIn": tokens_in,
                "tokensOut": tokens_out,
                "artifacts": artifacts,
            })
            # 异步抽取长期记忆（不阻塞响应，保留强引用防 GC）
            task = asyncio.create_task(memory.extract_and_store(
                req.user_id, conv_id, req.message, final_text, msg_id))
            _bg_tasks.add(task)
            task.add_done_callback(_bg_tasks.discard)
        except Exception as e:  # noqa: BLE001
            traceback.print_exc()
            try:
                await asyncio.to_thread(
                    db.log_llm, req.user_id, conv_id, current_agent, settings.llm_model,
                    tokens_in, tokens_out, int((time.time() - started) * 1000), tool_calls or None,
                    False, str(e),
                )
            except Exception:
                pass
            yield sse("error", {"message": "AI 服务暂时不稳定，请稍后再试；如果持续失败，请查看服务端日志。"})

    return StreamingResponse(
        event_gen(),
        media_type="text/event-stream",
        headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"},
    )
