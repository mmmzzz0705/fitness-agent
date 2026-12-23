"""Qdrant 向量库访问：RAG（动作知识 / 营养知识）+ 用户语义记忆。

Embedding 走本地 Ollama（bge-m3，1024 维）。
"""
import uuid

import httpx

from .config import settings

VECTOR_SIZE = 1024
EXERCISE_COLLECTION = "exercise_kb"
KNOWLEDGE_COLLECTION = "knowledge_kb"
MEMORY_COLLECTION = "user_memory"


def embed(texts: list[str]) -> list[list[float]]:
    with httpx.Client(base_url=settings.ollama_base_url, timeout=120) as c:
        r = c.post("/api/embed", json={"model": settings.ollama_embed_model, "input": texts})
        r.raise_for_status()
        return r.json()["embeddings"]


def ensure_collection(name: str, size: int = VECTOR_SIZE) -> None:
    with httpx.Client(base_url=settings.qdrant_url, timeout=15) as c:
        r = c.get(f"/collections/{name}")
        if r.status_code == 200:
            return
        c.put(f"/collections/{name}", json={"vectors": {"size": size, "distance": "Cosine"}}).raise_for_status()


def recreate_collection(name: str, size: int = VECTOR_SIZE) -> None:
    with httpx.Client(base_url=settings.qdrant_url, timeout=15) as c:
        c.delete(f"/collections/{name}")
        c.put(f"/collections/{name}", json={"vectors": {"size": size, "distance": "Cosine"}}).raise_for_status()


def upsert(name: str, points: list[dict]) -> None:
    with httpx.Client(base_url=settings.qdrant_url, timeout=60) as c:
        r = c.put(f"/collections/{name}/points?wait=true", json={"points": points})
        r.raise_for_status()


def search(name: str, vector: list[float], limit: int = 5, user_id: int | None = None) -> list[dict]:
    body: dict = {"vector": vector, "limit": limit, "with_payload": True}
    if user_id is not None:
        body["filter"] = {"must": [{"key": "user_id", "match": {"value": user_id}}]}
    with httpx.Client(base_url=settings.qdrant_url, timeout=20) as c:
        r = c.post(f"/collections/{name}/points/search", json=body)
        r.raise_for_status()
        return r.json().get("result", [])


def search_knowledge(query: str, top_k: int = 4) -> list[dict]:
    """在动作库 + 健身知识库两个集合中检索，返回带来源的片段。"""
    vec = embed([query])[0]
    results = []
    for name, source in ((EXERCISE_COLLECTION, "动作库"), (KNOWLEDGE_COLLECTION, "健身知识库")):
        try:
            for hit in search(name, vec, limit=top_k):
                payload = hit.get("payload") or {}
                item = {
                    "source": source,
                    "score": round(float(hit.get("score", 0)), 3),
                    "text": payload.get("text", ""),
                }
                if payload.get("category"):
                    item["category"] = payload["category"]
                if payload.get("source"):
                    item["ref"] = payload["source"]
                results.append(item)
        except Exception:
            continue
    results.sort(key=lambda x: -x["score"])
    return results[:top_k]


def add_user_memory(user_id: int, content: str, memory_type: str = "SUMMARY", importance: int = 3) -> None:
    ensure_collection(MEMORY_COLLECTION)
    vec = embed([content])[0]
    point = {
        "id": str(uuid.uuid4()),
        "vector": vec,
        "payload": {
            "user_id": user_id,
            "memory_type": memory_type,
            "content": content,
            "importance": importance,
        },
    }
    upsert(MEMORY_COLLECTION, [point])


def search_user_memories(user_id: int, query: str, limit: int = 3) -> list[str]:
    try:
        vec = embed([query])[0]
        hits = search(MEMORY_COLLECTION, vec, limit=limit, user_id=user_id)
        return [h["payload"]["content"] for h in hits if h.get("payload", {}).get("content")]
    except Exception:
        return []


def list_user_memories(user_id: int, limit: int = 50) -> list[dict]:
    """按 user_id 过滤列出语义记忆（Qdrant scroll）"""
    try:
        ensure_collection(MEMORY_COLLECTION)
        with httpx.Client(base_url=settings.qdrant_url, timeout=15) as c:
            r = c.post(f"/collections/{MEMORY_COLLECTION}/points/scroll", json={
                "filter": {"must": [{"key": "user_id", "match": {"value": user_id}}]},
                "limit": limit,
                "with_payload": True,
            })
            r.raise_for_status()
            points = r.json().get("result", {}).get("points", [])
            return [
                {
                    "id": str(p["id"]),
                    "content": (p.get("payload") or {}).get("content", ""),
                    "memory_type": (p.get("payload") or {}).get("memory_type", "SUMMARY"),
                }
                for p in points
            ]
    except Exception:
        return []


def delete_user_memory(user_id: int, point_id: str) -> None:
    with httpx.Client(base_url=settings.qdrant_url, timeout=15) as c:
        r = c.post(f"/collections/{MEMORY_COLLECTION}/points/delete?wait=true", json={
            "filter": {"must": [
                {"key": "user_id", "match": {"value": user_id}},
                {"has_id": [point_id]},
            ]}
        })
        r.raise_for_status()


def clear_user_memories(user_id: int) -> None:
    try:
        ensure_collection(MEMORY_COLLECTION)
        with httpx.Client(base_url=settings.qdrant_url, timeout=15) as c:
            r = c.post(f"/collections/{MEMORY_COLLECTION}/points/delete?wait=true", json={
                "filter": {"must": [{"key": "user_id", "match": {"value": user_id}}]}
            })
            r.raise_for_status()
    except Exception:
        pass
