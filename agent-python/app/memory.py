"""长期记忆：结构化画像（Spring user_profile）+ 事实记忆（MySQL agent_memory）+ 语义记忆（Qdrant user_memory）。

P0 调整：
- 画像格式化补齐饮食目标/性别/年龄（营养教练不再看不到用户配置的目标）
- 事实记忆改为「可覆盖」：抽取时传入已有事实，冲突/过时项通过 remove_fact_ids 删除
- 检索时过滤与画像重复的旧事实；画像在 prompt 中标注为权威
- 所有同步 IO（pymysql / httpx）放入线程池，避免阻塞 FastAPI 事件循环
- 异常处理分类：可降级失败记 warning 并继续，整体抽取失败记 exception，不再静默吞掉
"""
import asyncio
import json
import logging
import re
from datetime import date

from langchain_core.messages import HumanMessage, SystemMessage
from langchain_openai import ChatOpenAI

from . import db, rag, spring_client
from .config import settings

logger = logging.getLogger(__name__)

EXTRACT_PROMPT = """你是用户记忆抽取器。输入包含：本轮对话、用户当前画像、已有事实记忆列表（含 id）。
只输出 JSON：
{
  "facts": [{"type": "PREFERENCE|INJURY|GOAL|FACT", "content": "一句中文事实", "importance": 1-5}],
  "remove_fact_ids": [需要删除的旧事实 id],
  "profile_updates": {"goal": "增肌|减脂|力量|耐力|综合", "experience_level": "BEGINNER|INTERMEDIATE|ADVANCED", "weekly_frequency": 3, "equipment": "可用器械", "injuries": "伤病/限制", "preferences": "偏好", "height_cm": 175, "weight_kg": 70},
  "summary": "本轮对话的一句话摘要（含用户目标/偏好/结论，用于后续语义检索）"
}
规则：
- 用户画像字段是权威：画像里已有的信息（目标、水平、每周频率、器械、伤病、身高体重、饮食目标）不要再写成 facts。
- 只抽取用户明确说出的新信息，不要臆测；没有就 facts 为空数组、remove_fact_ids 为空数组、profile_updates 为空对象。
- 如果本轮信息与已有事实冲突（如器械变了、伤病恢复、频率变化），把冲突旧事实的 id 放进 remove_fact_ids，并写入新事实或更新画像。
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
    """读取用户画像。失败时降级为「暂无画像」，不阻断对话。"""
    try:
        data = spring_client.get(f"/internal/users/{user_id}/profile")
        return data or {}
    except Exception:  # noqa: BLE001 - 可降级：画像缺失时 Agent 仍可作答
        logger.warning("load profile failed, fallback to empty: user_id=%s", user_id, exc_info=True)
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
        ("gender", "性别"),
        ("birthYear", "出生年份"),
        ("experienceLevel", "训练水平"),
        ("weeklyFrequency", "每周训练次数"),
        ("heightCm", "身高 cm"),
        ("weightKg", "体重 kg"),
        ("equipment", "可用器械"),
        ("injuries", "伤病/限制"),
        ("preferences", "偏好"),
        ("dailyCalories", "每日热量目标 kcal"),
        ("proteinG", "每日蛋白目标 g"),
        ("carbsG", "每日碳水目标 g"),
        ("fatG", "每日脂肪目标 g"),
    ]
    level = {"BEGINNER": "新手", "INTERMEDIATE": "中级", "ADVANCED": "高级"}
    lines = []
    for key, label in rows:
        v = profile.get(key)
        if v in (None, ""):
            continue
        if key == "experienceLevel":
            v = level.get(v, v)
        if key == "birthYear":
            try:
                v = f"{v}（约 {date.today().year - int(v)} 岁）"
            except (TypeError, ValueError):
                # 出生年份不是数字时保留原值展示，不影响其余画像字段
                logger.debug("invalid birthYear in profile, keep raw value: birthYear=%r", v)
        lines.append(f"- {label}：{v}")
    return "\n".join(lines) if lines else "暂无（用户尚未填写画像）"


def _redundant(fact: dict, profile: dict) -> bool:
    """过滤与画像重复/明显过时的旧事实（画像为权威）。"""
    if not profile:
        return False
    mt = fact.get("memory_type") or ""
    content = fact.get("content") or ""
    if mt == "GOAL" and profile.get("goal"):
        return True
    if profile.get("equipment") and "器械" in content:
        return True
    if profile.get("weeklyFrequency") and "每周" in content and ("次" in content or "练" in content):
        return True
    if profile.get("injuries") and mt == "INJURY" and "旧伤" in content:
        return True
    return False


def retrieve_memories(user_id: int, query: str, profile: dict | None = None) -> list[str]:
    """检索事实记忆与语义记忆。任一来源失败时降级，保留其余来源。"""
    memories: list[str] = []
    try:
        for m in db.list_memories(user_id, 10):
            if _redundant(m, profile or {}):
                continue
            memories.append(f"[{m['memory_type']}] {m['content']}")
    except Exception:  # noqa: BLE001 - 可降级：事实记忆不可用时仍有画像与语义记忆
        logger.warning("load fact memories failed, continue without them: user_id=%s", user_id, exc_info=True)
    try:
        for s in rag.search_user_memories(user_id, query, 3):
            if s not in memories:
                memories.append(f"[摘要] {s}")
    except Exception:  # noqa: BLE001 - 可降级：语义检索不可用时仍有画像与事实记忆
        logger.warning("search semantic memories failed, continue without them: user_id=%s", user_id, exc_info=True)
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
        profile = await asyncio.to_thread(get_profile, user_id)
        existing = await asyncio.to_thread(db.list_memories, user_id, 50)
        existing_brief = [
            {"id": m["id"], "type": m.get("memory_type"), "content": m.get("content")}
            for m in existing
        ]
        user_payload = (
            f"当前画像：{json.dumps(profile, ensure_ascii=False, default=str)}\n"
            f"已有事实：{json.dumps(existing_brief, ensure_ascii=False)}\n\n"
            f"用户：{user_text}\n助手：{assistant_text[:1500]}"
        )
        resp = await llm.ainvoke([
            SystemMessage(content=EXTRACT_PROMPT),
            HumanMessage(content=user_payload[:4000]),
        ])
        text = resp.content if isinstance(resp.content, str) else str(resp.content)
        m = re.search(r"\{.*\}", text, re.S)
        if not m:
            logger.warning("memory extract skipped: no JSON object in LLM output: user_id=%s conv_id=%s",
                           user_id, conversation_id)
            return
        try:
            data = json.loads(m.group(0))
        except json.JSONDecodeError:
            logger.warning("memory extract skipped: invalid JSON from LLM: user_id=%s conv_id=%s",
                           user_id, conversation_id, exc_info=True)
            return
        if not isinstance(data, dict):
            logger.warning("memory extract skipped: LLM output is not a JSON object: user_id=%s conv_id=%s",
                           user_id, conversation_id)
            return

        for fid in data.get("remove_fact_ids") or []:
            try:
                await asyncio.to_thread(db.delete_memory_row, user_id, int(fid))
            except Exception:  # noqa: BLE001 - 单条失败不影响其余抽取结果
                logger.warning("remove fact failed: user_id=%s fact_id=%s", user_id, fid, exc_info=True)

        for fact in data.get("facts") or []:
            content = (fact.get("content") or "").strip()
            if not content:
                continue
            try:
                await asyncio.to_thread(
                    db.add_memory_row, user_id, fact.get("type") or "FACT", content,
                    int(fact.get("importance") or 3), source_message_id)
            except Exception:  # noqa: BLE001 - 单条失败不影响其余抽取结果
                logger.warning("add fact failed: user_id=%s type=%s", user_id, fact.get("type"), exc_info=True)

        updates = data.get("profile_updates") or {}
        if updates:
            try:
                await asyncio.to_thread(update_profile, user_id, updates)
            except Exception:  # noqa: BLE001 - 画像更新失败不阻塞其余记忆写入
                logger.warning("update profile failed: user_id=%s fields=%s",
                               user_id, sorted(updates) if isinstance(updates, dict) else type(updates).__name__,
                               exc_info=True)

        summary = (data.get("summary") or "").strip()
        if summary:
            try:
                await asyncio.to_thread(rag.add_user_memory, user_id, summary)
            except Exception:  # noqa: BLE001 - 语义摘要失败不影响已写入的事实
                logger.warning("save semantic memory failed: user_id=%s", user_id, exc_info=True)
    except Exception:  # noqa: BLE001 - 后台抽取任务：整体失败只记日志，不影响对话主流程
        logger.exception("memory extract failed: user_id=%s conv_id=%s", user_id, conversation_id)
