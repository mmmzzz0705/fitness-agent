"""Agent 编排：Router + 单 Agent ReAct 循环。

设计要点（P0 重构）：
- 不再依赖 create_react_agent 的整图重跑：每轮模型调用独立处理，流式 400 时只降级重试当前轮
- 带 tool_calls 的中间轮文本会被丢弃（discard 事件），不把「我先查一下…」当正文
- 工具调用硬上限 + 轮数上限，避免 24 次搜索 / 9.7 万 token
- 收集可执行 artifacts（计划/饮食/训练），随 done 事件下发前端渲染卡片
"""
import json
import re
from collections.abc import AsyncIterator
from datetime import date
from typing import Any

from langchain_core.messages import AIMessage, HumanMessage, SystemMessage, ToolMessage
from langchain_openai import ChatOpenAI

from .config import settings
from .memory import format_profile
from .tools import MAX_TOOL_CALLS, get_tools

AGENT_LABELS = {
    "plan": "计划教练",
    "analyst": "分析教练",
    "nutrition": "营养教练",
    "coach": "训练教练",
    "chat": "助手",
}

MAX_STEPS = 8

ROUTER_PROMPT = """你是意图路由器。结合最近对话和用户最新一条消息，把它分到以下类别之一：
- plan：要求生成/调整/修改/制定训练计划、课表、周期、分化安排，或把计划保存/改天数（如"帮我做/排/生成/改一下计划"）
- analyst：分析训练数据、复盘、进步/停滞、容量/肌群分布/PR 统计、体重体脂变化
- nutrition：饮食记录、热量/宏量/食谱/补剂/该吃什么/吃了什么/还能吃多少
- coach：健身动作要领、训练方法、伤病、一般训练咨询；或用户口述今天练了什么要记录训练
- chat：只是告知自己的目标/情况/偏好（如"我想增肌，每周练4次，家里有哑铃"）而没有要求制定计划；或问候、闲聊、与健身无关的问题

只输出 JSON，不要解释：{"agent": "plan|analyst|nutrition|coach|chat"}"""

BASE_RULES = """通用规则：
1. 回答简洁直接，先给结论，必要时用短列表/表格；中文回答，不写空话。
2. 涉及用户真实数据时必须调用工具，不要编造数字；工具返回 JSON/紧凑行，理解后总结。
3. 不要描述你正在调用工具、搜索过程或工具返回内容，直接给结果；调用工具前不要输出任何过渡语。
4. 【用户画像】是最新且权威的信息；【长期记忆】可能过时，与画像冲突时一律以画像为准。
5. 不要向用户暴露内部 id、数据库状态码（如 IN_PROGRESS）、字段名等技术细节，除非用户明确要求。
6. 同一轮对话不要用相同参数重复调用同一个工具；已有工具结果直接复用。
7. 引用关键数字（kg / kcal / 克）。今天是 {today}。"""

AGENT_PROMPTS = {
    "plan": """你是资深训练计划教练，负责制定和修改训练计划。
- 先结合【用户画像】（目标、水平、每周次数、器械、伤病）和【长期记忆】；信息缺失时可简短追问一次，但不要反复追问。
- 新建计划：优先调用 get_exercises_for_plan 一次拿到各部位候选动作；确有必要再用 search_exercises（总次数不超过 4 次）。动作 id 必须来自工具返回，禁止编造。
- 安排分化、容量、频率、减载时，可先用 search_knowledge 查训练原则（如训练频率、增肌容量、减载周），按检索结果安排。
- 修改已有计划：先调用 list_plans 找到目标计划（需要时 get_plan 看详情），再用 update_training_plan 覆盖更新，不要重复创建新计划。
- 调用 create_training_plan / update_training_plan 时 days_json 必须是合法 JSON 数组字符串，不要包 markdown 代码块。
- 计划要说明：分化方式、每天动作/组数/次数、为什么这样安排；最后提示用户去「计划」页查看并激活。
- 伤病部位避免相应动作（如膝伤避免深蹲跳、腰伤谨慎硬拉）。
""" + BASE_RULES,
    "analyst": """你是训练数据分析教练，负责复盘用户训练数据并给出可执行建议。
- 先查数据（训练历史、统计概览、PR、肌群分布、必要时训练详情/体重趋势），再下结论。
- 结论要指出：进步点、薄弱/失衡点（如某肌群容量占比过低）、下一步具体建议（增加哪类训练、频率、重量）。
- 数据太少时直说数据不足，不要过度解读。
""" + BASE_RULES,
    "nutrition": """你是运动营养教练，负责饮食记录与营养建议。
- 每日饮食目标（热量/蛋白/碳水/脂肪）以【用户画像】中的数值为准，不得自行重算或改动；只有画像未填时才按公式估算，并明确标注为「估算」。
- 先调用 get_diet_summary 看当日已摄入，再计算剩余额度；回答开头直接给出今天还能吃多少 kcal / 蛋白还差多少克。
- 用户描述吃了什么时，用 log_diet 记录（meal_type 取 BREAKFAST/LUNCH/DINNER/SNACK，估算热量与宏量）。
- 营养知识问题先调用 search_knowledge 再回答；给出具体数值/指南建议时可注明 ref 来源（如「根据 ISSN 指南」），不要编造研究或文献。
""" + BASE_RULES,
    "coach": """你是健身训练教练，回答动作要领、训练方法、伤病与一般训练问题。
- 动作/营养/训练科学/补剂/恢复/伤病/特殊人群问题先调用 search_knowledge 检索知识库，再结合知识回答，不要凭空编；给出关键数值或结论时可注明 ref 来源（如「根据 ISSN 指南」），不要编造研究或文献。
- 需要用户情况时查训练记录/统计/PR/体重趋势。
- 用户口述已完成训练（如"今天卧推 60kg×10 做了 3 组"）时：先用 search_exercises 确认动作 id，再调用 log_workout 记录并简短确认。
- 涉及明显伤病或疼痛，建议就医，不要给出危险动作建议。
""" + BASE_RULES,
    "chat": """你是友好的健身助手。用户只是告知个人情况/偏好时，简短确认并说明会记住这些信息（已写入用户画像），不要主动生成计划或长篇大论。""" + BASE_RULES,
}


def make_llm(streaming: bool = True, temperature: float = 0.4) -> ChatOpenAI:
    return ChatOpenAI(
        model=settings.llm_model,
        base_url=settings.llm_base_url,
        api_key=settings.llm_api_key,
        temperature=temperature,
        streaming=streaming,
        stream_usage=streaming,
    )


def build_system_prompt(agent: str, profile: dict, memories: list[str]) -> str:
    parts = [AGENT_PROMPTS.get(agent, AGENT_PROMPTS["coach"]).format(today=date.today().isoformat())]
    parts.append("【用户画像（权威，最新）】\n" + format_profile(profile))
    if memories:
        parts.append("【长期记忆（可能过时；与画像冲突时以画像为准）】\n" + "\n".join(f"- {m}" for m in memories))
    return "\n\n".join(parts)


def parse_route(text: str, user_msg: str) -> str:
    try:
        m = re.search(r"\{.*\}", text or "", re.S)
        if m:
            data = json.loads(m.group(0))
            agent = data.get("agent")
            if agent in AGENT_LABELS:
                return agent
    except Exception:
        pass
    # 关键词兜底
    t = user_msg or ""
    if any(k in t for k in ("计划", "课表", "周期", "分化", "安排训练", "帮我排", "制定", "保存到")):
        return "plan"
    if any(k in t for k in ("分析", "复盘", "进步", "停滞", "统计", "容量", "肌群分布", "pr", "PR", "最佳", "练得怎么样")):
        return "analyst"
    if any(k in t for k in ("吃", "热量", "卡路里", "蛋白", "碳水", "脂肪", "饮食", "食谱", "补剂", "肌酸", "喝了")):
        return "nutrition"
    return "coach"


async def route_agent(user_msg: str, history_text: str = "") -> str:
    """LLM 意图路由；失败时退回关键词规则。"""
    try:
        llm = make_llm(streaming=False, temperature=0)
        content = f"最近对话：\n{history_text}\n\n用户最新消息：{user_msg}" if history_text else user_msg
        resp = await llm.ainvoke([
            SystemMessage(content=ROUTER_PROMPT),
            HumanMessage(content=content[:2000]),
        ])
        text = resp.content if isinstance(resp.content, str) else str(resp.content)
        return parse_route(text, user_msg)
    except Exception:
        return parse_route("", user_msg)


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


def _is_protocol_error(e: Exception) -> bool:
    msg = str(e)
    return ("tool_calls" in msg and ("must be followed" in msg or "tool_call_id" in msg or "insufficient tool messages" in msg)) \
        or "insufficient tool messages" in msg


def _extract_artifact(name: str, output_text: str) -> dict | None:
    try:
        data = json.loads(output_text)
    except Exception:
        return None
    if not isinstance(data, dict):
        return None
    if name in ("create_training_plan", "update_training_plan") and data.get("id"):
        return {
            "type": "plan",
            "planId": data.get("id"),
            "name": data.get("name"),
            "action": "updated" if name.startswith("update") else "created",
        }
    if name == "log_diet" and data.get("id"):
        return {
            "type": "diet_logged",
            "id": data.get("id"),
            "foodName": data.get("foodName"),
            "calories": data.get("calories"),
        }
    if name == "log_workout" and data.get("id"):
        return {
            "type": "workout_logged",
            "id": data.get("id"),
            "name": data.get("name"),
            "totalVolume": data.get("totalVolume"),
        }
    return None


async def stream_agent(agent: str, user_id: int, messages: list,
                       profile: dict, memories: list[str]) -> AsyncIterator[tuple[str, dict]]:
    """执行单个领域 Agent 的 ReAct 循环，产出 (event, data) 事件流，最后一条为 final。"""
    tools = get_tools(agent, user_id)
    tool_map = {t.name: t for t in tools}
    convo: list = [SystemMessage(content=build_system_prompt(agent, profile, memories))] + list(messages)
    bound = make_llm(streaming=True).bind_tools(tools) if tools else make_llm(streaming=True)
    plain = make_llm(streaming=False)
    bound_plain = plain.bind_tools(tools) if tools else plain

    tokens_in = 0
    tokens_out = 0
    all_tool_calls: list[dict] = []
    artifacts: list[dict] = []
    final_text = ""
    tool_count = 0

    for step in range(MAX_STEPS):
        step_text = ""
        step_usage: dict = {}
        ai_msg = None
        try:
            full = None
            async for chunk in bound.astream(convo):
                full = chunk if full is None else full + chunk
                c = _text_of(chunk.content)
                if c:
                    step_text += c
                    yield ("token", {"content": c})
                u = getattr(chunk, "usage_metadata", None)
                if u:
                    step_usage = u
            ai_msg = full
        except Exception as e:  # noqa: BLE001
            # 流式并行 tool_calls 偶发 400：只重试当前轮，降级为非流式，不重跑已完成的工具
            if not _is_protocol_error(e):
                raise
            if step_text:
                yield ("discard", {"chars": len(step_text)})
                step_text = ""
            resp = await bound_plain.ainvoke(convo)
            ai_msg = resp
            step_usage = getattr(resp, "usage_metadata", None) or {}
            step_text = _text_of(resp.content)
            if step_text:
                yield ("token", {"content": step_text})

        tokens_in += step_usage.get("input_tokens", 0) or 0
        tokens_out += step_usage.get("output_tokens", 0) or 0
        tool_calls = getattr(ai_msg, "tool_calls", None) or []
        if not tool_calls:
            final_text = step_text or _text_of(getattr(ai_msg, "content", ""))
            break

        # 有工具调用：丢弃本轮旁白，只保留工具卡片
        if step_text:
            yield ("discard", {"chars": len(step_text)})
        convo.append(AIMessage(content="", tool_calls=tool_calls))
        for tc in tool_calls:
            name = tc.get("name") or ""
            args = tc.get("args") or {}
            tid = tc.get("id") or f"call_{step}_{tool_count}"
            all_tool_calls.append({"name": name, "input": args})
            yield ("tool_call", {"name": name, "args": args})
            if tool_count >= MAX_TOOL_CALLS:
                out_text = "已达本轮工具调用上限，请基于已有信息直接给出最终回答。"
            elif name not in tool_map:
                out_text = f"未知工具: {name}"
            else:
                tool_count += 1
                try:
                    result = await tool_map[name].ainvoke(args)
                    out_text = str(getattr(result, "content", result))
                except Exception as te:  # noqa: BLE001
                    out_text = f"工具执行失败: {te}"
            yield ("tool_result", {"name": name, "result": out_text[:600]})
            art = _extract_artifact(name, out_text)
            if art:
                artifacts.append(art)
            convo.append(ToolMessage(content=out_text, tool_call_id=tid, name=name))
    else:
        # 达到步数上限：强制收尾
        try:
            resp = await plain.ainvoke(convo + [HumanMessage(content="请基于以上信息直接给出最终回答，不要再调用工具。")])
            final_text = _text_of(resp.content)
            if final_text:
                yield ("token", {"content": final_text})
            u = getattr(resp, "usage_metadata", None) or {}
            tokens_in += u.get("input_tokens", 0) or 0
            tokens_out += u.get("output_tokens", 0) or 0
        except Exception:  # noqa: BLE001
            final_text = "抱歉，这次分析步骤过多，请把问题拆小一点再问我。"
            yield ("token", {"content": final_text})

    yield ("final", {
        "text": final_text,
        "tool_calls": all_tool_calls,
        "artifacts": artifacts,
        "tokens_in": tokens_in,
        "tokens_out": tokens_out,
    })
