"""把健身知识库（docs/data/fitness_kb/*.json）写入 Qdrant 的 knowledge_kb 集合。

幂等：每次重建 knowledge_kb（不动 exercise_kb / user_memory）。
用法（在 agent-python 目录）：
  .venv/Scripts/python.exe ../scripts/import_knowledge.py
"""
import glob
import json
import sys
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "agent-python"))

from app import rag  # noqa: E402

KB_DIR = ROOT / "docs" / "data" / "fitness_kb"
BATCH_SIZE = 16
REQUIRED_FIELDS = ("id", "category", "title", "content", "source")


def load_entries(kb_dir: Path = KB_DIR) -> list[dict]:
    """读取全部知识条目并按 id 去重校验。"""
    entries: list[dict] = []
    seen: set[str] = set()
    for path in sorted(glob.glob(str(kb_dir / "*.json"))):
        data = json.loads(Path(path).read_text(encoding="utf-8"))
        if not isinstance(data, list):
            raise ValueError(f"{path} 必须是 JSON 数组")
        for item in data:
            missing = [f for f in REQUIRED_FIELDS if not str(item.get(f) or "").strip()]
            if missing:
                raise ValueError(f"{path} 条目缺少字段 {missing}: {item.get('id')}")
            if item["id"] in seen:
                raise ValueError(f"重复的知识 id: {item['id']}")
            seen.add(item["id"])
            entries.append(item)
    return entries


def _doc(entry: dict) -> str:
    return f"【{entry['category']}】{entry['title']}：{entry['content']}"


def _point_id(entry_id: str) -> str:
    return str(uuid.uuid5(uuid.NAMESPACE_URL, f"fitness-kb:{entry_id}"))


def build_points(entries: list[dict]) -> list[dict]:
    """批量 embedding 并组装 Qdrant points。"""
    points: list[dict] = []
    for start in range(0, len(entries), BATCH_SIZE):
        batch = entries[start:start + BATCH_SIZE]
        docs = [_doc(e) for e in batch]
        vectors = rag.embed(docs)
        for entry, doc, vec in zip(batch, docs, vectors):
            points.append({
                "id": _point_id(entry["id"]),
                "vector": vec,
                "payload": {
                    "topic": entry["title"],
                    "category": entry["category"],
                    "text": doc,
                    "source": entry["source"],
                    "keywords": entry.get("keywords") or [],
                },
            })
        print(f"  knowledge embedded: {len(points)}/{len(entries)}", flush=True)
    return points


def main() -> None:
    entries = load_entries()
    if not entries:
        raise SystemExit("知识库为空，请检查 docs/data/fitness_kb/*.json")
    print(f"loaded {len(entries)} knowledge entries")
    rag.recreate_collection(rag.KNOWLEDGE_COLLECTION)
    points = build_points(entries)
    rag.upsert(rag.KNOWLEDGE_COLLECTION, points)
    print(f"{rag.KNOWLEDGE_COLLECTION}: {len(points)} points")


if __name__ == "__main__":
    main()
