import asyncio
import json
import time
from typing import Any

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import StreamingResponse
from langchain_core.messages import AIMessage, HumanMessage
from pydantic import BaseModel

from . import db, memory, rag
from .agent import AGENT_LABELS, build_graph
from .config import settings

app = FastAPI(title="Fitness Agent Service", version="0.4.0")


class ChatRequest(BaseModel):
    user_id: int
    conversation_id: int | None = None
    message: str


def check_token(request: Request) -> None:
    if request.headers.get("X-Internal-Token") != settings.internal_token:
        raise HTTPException(status_code=401, detail="invalid internal token")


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
    title: str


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

    conv_id = req.conversation_id
    if not conv_id:
        conv_id = db.create_conversation(req.user_id, req.message.strip()[:30] or "新会话")
    else:
        conv = db.get_conversation(conv_id)
        if not conv or conv["user_id"] != req.user_id:
            raise HTTPException(status_code=404, detail="conversation not found")

    db.add_message(conv_id, "USER", req.message)
    history = db.list_messages(conv_id, req.user_id)
    lc_messages = [
        HumanMessage(content=m["content"] or "") if m["role"] == "USER" else AIMessage(content=m["content"] or "")
        for m in history
        if m["role"] in ("USER", "ASSISTANT") and m["content"]
    ]
    # 控制上下文成本：只带最近 12 条消息（约 6 轮），更早的由长期记忆（画像/事实/语义摘要）承载
    MAX_HISTORY_MESSAGES = 12
    if len(lc_messages) > MAX_HISTORY_MESSAGES:
        lc_messages = lc_messages[-MAX_HISTORY_MESSAGES:]

    # 加载长期记忆：结构化画像 + 事实记忆 + 语义记忆检索
    profile = await asyncio.to_thread(memory.get_profile, req.user_id)
    memories = await asyncio.to_thread(memory.retrieve_memories, req.user_id, req.message)

    async def event_gen():
        graph = build_graph(req.user_id)
        started = time.time()
        tokens_in = 0
        tokens_out = 0
        tool_calls: list[dict] = []
        final_text = ""
        last_content = ""
        current_agent = "coach"
        agent_emitted = False
        max_attempts = 3
        try:
            for attempt in range(max_attempts):
                try:
                    async for event in graph.astream_events(
                        {"messages": lc_messages, "profile": profile, "memories": memories, "agent": ""},
                        version="v2",
                    ):
                        kind = event.get("event")
                        name = event.get("name")
                        if kind == "on_chain_end" and name == "router":
                            out = event.get("data", {}).get("output") or {}
                            if isinstance(out, dict) and out.get("agent") in AGENT_LABELS:
                                current_agent = out["agent"]
                            if not agent_emitted:
                                agent_emitted = True
                                yield sse("agent", {"agent": current_agent, "label": AGENT_LABELS[current_agent]})
                        elif kind == "on_chat_model_stream":
                            content = _text_of(event["data"]["chunk"].content)
                            if content:
                                final_text += content
                                yield sse("token", {"content": content})
                        elif kind == "on_chat_model_end":
                            out = event["data"].get("output")
                            usage = getattr(out, "usage_metadata", None) or {}
                            tokens_in += usage.get("input_tokens", 0) or 0
                            tokens_out += usage.get("output_tokens", 0) or 0
                            text = _text_of(getattr(out, "content", ""))
                            if text:
                                last_content = text
                        elif kind == "on_tool_start":
                            args = event["data"].get("input") or {}
                            tool_calls.append({"name": name, "input": args})
                            yield sse("tool_call", {"name": name, "args": args})
                        elif kind == "on_tool_end":
                            output = event["data"].get("output")
                            text = str(getattr(output, "content", output))
                            yield sse("tool_result", {"name": name, "result": text[:600]})
                    break
                except Exception as e:  # noqa: BLE001
                    msg = str(e)
                    # DeepSeek 流式并行工具调用偶发 400：重置状态后自动重试
                    retryable = ("tool_calls" in msg and "tool_call_id" in msg) or "insufficient tool messages" in msg
                    if attempt < max_attempts - 1 and retryable:
                        final_text = ""
                        last_content = ""
                        tokens_in = 0
                        tokens_out = 0
                        tool_calls.clear()
                        yield sse("reset", {"attempt": attempt + 1})
                        await asyncio.sleep(0.5)
                        continue
                    raise

            if not final_text and last_content:
                final_text = last_content
                yield sse("token", {"content": last_content})

            db.touch_conversation(conv_id)
            msg_id = db.add_message(
                conv_id, "ASSISTANT", final_text, agent_name=current_agent,
                tool_calls=tool_calls or None, tokens_in=tokens_in, tokens_out=tokens_out,
            )
            db.log_llm(
                req.user_id, conv_id, current_agent, settings.llm_model, tokens_in, tokens_out,
                int((time.time() - started) * 1000), tool_calls or None,
            )
            yield sse("done", {
                "conversationId": conv_id,
                "messageId": msg_id,
                "agent": current_agent,
                "label": AGENT_LABELS[current_agent],
                "tokensIn": tokens_in,
                "tokensOut": tokens_out,
            })
            # 异步抽取长期记忆（不阻塞响应）
            asyncio.create_task(memory.extract_and_store(
                req.user_id, conv_id, req.message, final_text, msg_id))
        except Exception as e:  # noqa: BLE001
            db.log_llm(
                req.user_id, conv_id, current_agent, settings.llm_model, tokens_in, tokens_out,
                int((time.time() - started) * 1000), tool_calls or None,
                success=False, error_msg=str(e),
            )
            yield sse("error", {"message": str(e)})

    return StreamingResponse(
        event_gen(),
        media_type="text/event-stream",
        headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"},
    )
