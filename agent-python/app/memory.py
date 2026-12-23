"""长期记忆：结构化画像（Spring user_profile）+ 事实记忆（MySQL agent_memory）+ 语义记忆（Qdrant user_memory）。"""
import json
import re

from langchain_core.messages import HumanMessage, SystemMessage
from langchain_openai import ChatOpenAI

from . import db, rag, spring_client
from .config import settings

EXTRACT_PROMPT = """你是用户记忆抽取器。根据这一轮对话，抽取值得长期记住的用户信息，只输出 JSON：
{
  "facts": [{"type": "PREFERENCE|INJURY|GOAL|FACT", "content": "一句中文事实", "importance": 1-5}],
  "profile_updates": {"goal": "增肌|减脂|力量|耐力|综合", "experience_level": "BEGINNER|INTERMEDIATE|ADVANCED", "weekly_frequency": 3, "equipment": "可用器械", "injuries": "伤病/限制", "preferences": "偏好", "height_cm": 175, "weight_kg": 70},
  "summary": "本轮对话的一句话摘要（含用户目标/偏好/结论，用于后续语义检索）"
}
规则：
- 只抽取用户明确说出的信息，不要臆测；没有就 facts 为空数组、profile_updates 为空对象。
- profile_updates 只填本轮明确提到的字段，未提到的字段不要出现。
- summary 必须是完整的一句中文。"""

FIELD_MAP = {
    "goal": "goal",
    "gender": "gender",
    "birth_year": "birthYear",
    "height_cm": "heightCm",
    "weight_kg": "weightKg",
    "experience_level": "experienceLevel",
    "weekly_frequency": "weeklyFrequency",
    "equipment": "equipment",
    "injuries": "injuries",
    "preferences": "preferences",
}


def get_profile(user_id: int) -> dict:
    try:
        data = spring_client.get(f"/internal/users/{user_id}/profile")
        return data or {}
    except Exception:
        return {}


def update_profile(user_id: int, updates: dict) -> None:
    payload = {}
    for key, value in (updates or {}).items():
        java_key = FIELD_MAP.get(key)
        if java_key and value not in (None, "", []):
            payload[java_key] = value
    if payload:
        spring_client.put(f"/internal/users/{user_id}/profile", payload)


def format_profile(profile: dict) -> str:
    if not profile:
        return "暂无（用户尚未填写画像）"
    rows = [
        ("goal", "目标"),
        ("experienceLevel", "训练水平"),
        ("weeklyFrequency", "每周训练次数"),
        ("heightCm", "身高 cm"),
        ("weightKg", "体重 kg"),
        ("equipment", "可用器械"),
        ("injuries", "伤病/限制"),
        ("preferences", "偏好"),
    ]
    level = {"BEGINNER": "新手", "INTERMEDIATE": "中级", "ADVANCED": "高级"}
    lines = []
    for key, label in rows:
        v = profile.get(key)
        if v in (None, ""):
            continue
        if key == "experienceLevel":
            v = level.get(v, v)
        lines.append(f"- {label}：{v}")
    return "\n".join(lines) if lines else "暂无（用户尚未填写画像）"


def retrieve_memories(user_id: int, query: str) -> list[str]:
    memories: list[str] = []
    try:
        for m in db.list_memories(user_id, 10):
            memories.append(f"[{m['memory_type']}] {m['content']}")
    except Exception:
        pass
    try:
        for s in rag.search_user_memories(user_id, query, 3):
            if s not in memories:
                memories.append(f"[摘要] {s}")
    except Exception:
        pass
    return memories


async def extract_and_store(user_id: int, conversation_id: int, user_text: str,
                            assistant_text: str, source_message_id: int | None = None) -> None:
    """对话结束后异步执行：抽取事实 / 更新画像 / 写语义记忆。失败不影响主流程。"""
    try:
        llm = ChatOpenAI(
            model=settings.llm_model,
            base_url=settings.llm_base_url,
            api_key=settings.llm_api_key,
            temperature=0,
            streaming=False,
        )
        resp = await llm.ainvoke([
            SystemMessage(content=EXTRACT_PROMPT),
            HumanMessage(content=f"用户：{user_text}\n助手：{assistant_text[:1500]}"),
        ])
        text = resp.content if isinstance(resp.content, str) else str(resp.content)
        m = re.search(r"\{.*\}", text, re.S)
        if not m:
            return
        data = json.loads(m.group(0))

        for fact in data.get("facts") or []:
            content = (fact.get("content") or "").strip()
            if not content:
                continue
            try:
                db.add_memory_row(user_id, fact.get("type") or "FACT", content,
                                  int(fact.get("importance") or 3), source_message_id)
            except Exception:
                pass

        updates = data.get("profile_updates") or {}
        if updates:
            try:
                update_profile(user_id, updates)
            except Exception:
                pass

        summary = (data.get("summary") or "").strip()
        if summary:
            try:
                rag.add_user_memory(user_id, summary)
            except Exception:
                pass
    except Exception as e:  # noqa: BLE001
        print("memory extract failed:", e)
