"""把动作库 + 健身知识库写入 Qdrant（幂等：每次重建集合）。

用法（在 agent-python 目录）：
  .venv/Scripts/python.exe ../scripts/build_rag.py
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "agent-python"))
sys.path.insert(0, str(ROOT / "scripts"))

from app import rag  # noqa: E402
from import_knowledge import build_points, load_entries  # noqa: E402

INDEX = ROOT / "docs" / "data" / "exercises_zh_index.json"
TEXT = ROOT / "docs" / "data" / "exercises_zh_text.json"


def main():
    idx = json.loads(INDEX.read_text(encoding="utf-8"))
    text = json.loads(TEXT.read_text(encoding="utf-8"))
    dicts = idx["dicts"]
    names = idx["names"]

    # 复用 import 脚本的分类函数
    from import_exercises_zh import classify  # noqa: E402

    print("recreating collections...")
    rag.recreate_collection(rag.EXERCISE_COLLECTION)
    rag.recreate_collection(rag.KNOWLEDGE_COLLECTION)
    rag.ensure_collection(rag.MEMORY_COLLECTION)

    # 动作知识库
    points = []
    batch_texts = []
    batch_meta = []
    for item in idx["items"]:
        ex_id, name_en, body_part, equipment, target, muscle_group, media_id, secondary = item
        name_zh = names.get(ex_id) or name_en
        big, sub = classify(target, name_en, name_zh)
        steps = text.get(ex_id) or []
        doc = (
            f"{name_zh}（{name_en}）\n"
            f"部位：{big} · {sub}\n"
            f"器械：{dicts['equipment'].get(equipment, equipment)}\n"
            f"要领：{' '.join(steps)[:700]}"
        )
        batch_texts.append(doc)
        batch_meta.append({
            "exercise_id": int(ex_id),
            "name": name_zh,
            "name_en": name_en,
            "body_part": big,
            "sub_muscle": sub,
            "equipment": dicts["equipment"].get(equipment, equipment),
            "text": doc,
        })
        if len(batch_texts) >= 16:
            vecs = rag.embed(batch_texts)
            points += [{"id": m["exercise_id"], "vector": v, "payload": m} for m, v in zip(batch_meta, vecs)]
            print(f"  exercises embedded: {len(points)}", flush=True)
            batch_texts, batch_meta = [], []
    if batch_texts:
        vecs = rag.embed(batch_texts)
        points += [{"id": m["exercise_id"], "vector": v, "payload": m} for m, v in zip(batch_meta, vecs)]
    rag.upsert(rag.EXERCISE_COLLECTION, points)
    print(f"exercise_kb: {len(points)} points")

    # 健身知识库（docs/data/fitness_kb/*.json）
    entries = load_entries()
    nut_points = build_points(entries)
    rag.upsert(rag.KNOWLEDGE_COLLECTION, nut_points)
    print(f"{rag.KNOWLEDGE_COLLECTION}: {len(nut_points)} points")


if __name__ == "__main__":
    main()
