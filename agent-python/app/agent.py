"""LangGraph 多 Agent 编排：Router → Planner / Coach / Analyst / Nutrition / Chat。

- Router 节点用 LLM 做意图分类（失败时按关键词兜底）
- 每个领域 Agent 是独立的 ReAct 图（create_react_agent），只绑定自己的工具集和 system prompt
- 画像（结构化记忆）与长期记忆注入 system prompt
"""
import json
import re
from datetime import date
from typing import Annotated, TypedDict

from langchain_core.messages import HumanMessage, SystemMessage
from langchain_openai import ChatOpenAI
from langgraph.graph import END, START, StateGraph
from langgraph.graph.message import add_messages
from langgraph.prebuilt import create_react_agent

from .config import settings
from .memory import format_profile
from .tools import get_tools

AGENT_LABELS = {
    "plan": "计划教练",
    "analyst": "分析教练",
    "nutrition": "营养教练",
    "coach": "训练教练",
    "chat": "助手",
}

ROUTER_PROMPT = """你是意图路由器。根据用户最新一条消息，把它分到以下类别之一：
- plan：**明确要求**生成/调整/制定训练计划、课表、周期、分化安排（如"帮我做/排/生成一个计划"）
- analyst：分析训练数据、复盘、进步/停滞、容量/肌群分布/PR 统计
- nutrition：饮食记录、热量/宏量/食谱/补剂/该吃什么/吃了什么
- coach：健身动作要领、训练方法、伤病、一般训练咨询
- chat：只是告知自己的目标/情况/偏好（如"我想增肌，每周练4次，家里有哑铃"）而没有要求制定计划；或问候、闲聊

只输出 JSON，不要解释：{"agent": "plan|analyst|nutrition|coach|chat"}"""

BASE_RULES = """通用规则：
1. 回答简洁直接，先给结论，必要时用短列表；中文回答，不写空话。
2. 涉及用户真实数据时必须调用工具，不要编造数字；工具返回 JSON，理解后总结。
3. 引用关键数字（kg / kcal / 克）。今天是 {today}。"""

AGENT_PROMPTS = {
    "plan": """你是资深训练计划教练，负责制定和调整训练计划。
- 先结合【用户画像】（目标、水平、每周次数、器械、伤病）和【长期记忆】；信息缺失时可简短追问一次，但不要反复追问。
- 先用 search_exercises 找动作 id（不要编造 id），再调用 create_training_plan 保存为草稿。
- 控制调用次数：每个部位搜索 1-2 次关键词即可，整个计划 search_exercises 总次数不超过 8 次。
- 计划要说明：分化方式、每天动作/组数/次数、为什么这样安排；最后提示用户去「计划」页查看并激活。
- 伤病部位避免相应动作（如膝伤避免深蹲跳、腰伤谨慎硬拉）。
""" + BASE_RULES,
    "analyst": """你是训练数据分析教练，负责复盘用户训练数据并给出可执行建议。
- 先查数据（训练历史、统计概览、PR、肌群分布、必要时训练详情），再下结论。
- 结论要指出：进步点、薄弱/失衡点（如某肌群容量占比过低）、下一步具体建议（增加哪类训练、频率、重量）。
- 数据太少时直说数据不足，不要过度解读。
""" + BASE_RULES,
    "nutrition": """你是运动营养教练，负责饮食记录与营养建议。
- 查当日饮食汇总（get_diet_summary），结合用户目标（增肌/减脂）给出热量与蛋白/碳水/脂肪建议。
- 用户描述吃了什么时，用 log_diet 记录（meal_type 取 BREAKFAST/LUNCH/DINNER/SNACK，估算热量与宏量）。
- 营养知识问题先调用 search_knowledge 再回答。
""" + BASE_RULES,
    "coach": """你是健身训练教练，回答动作要领、训练方法、伤病与一般训练问题。
- 动作/营养/训练科学问题先调用 search_knowledge 检索知识库，再结合知识回答，不要凭空编。
- 需要用户情况时查训练记录/统计/PR。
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
    )


def build_system_prompt(agent: str, profile: dict, memories: list[str]) -> str:
    parts = [AGENT_PROMPTS.get(agent, AGENT_PROMPTS["coach"]).format(today=date.today().isoformat())]
    parts.append("【用户画像】\n" + format_profile(profile))
    if memories:
        parts.append("【长期记忆】\n" + "\n".join(f"- {m}" for m in memories))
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
    if any(k in t for k in ("计划", "课表", "周期", "分化", "安排训练", "帮我排")):
        return "plan"
    if any(k in t for k in ("分析", "复盘", "进步", "停滞", "统计", "容量", "肌群分布", "pr", "PR", "最佳")):
        return "analyst"
    if any(k in t for k in ("吃", "热量", "卡路里", "蛋白", "碳水", "脂肪", "饮食", "食谱", "补剂", "肌酸", "喝了")):
        return "nutrition"
    return "coach"


class AgentState(TypedDict):
    messages: Annotated[list, add_messages]
    profile: dict
    memories: list[str]
    agent: str


def build_graph(user_id: int):
    llm = make_llm(streaming=True)
    router_llm = make_llm(streaming=False, temperature=0)
    toolsets = {name: get_tools(name, user_id) for name in AGENT_LABELS}

    async def router(state: AgentState):
        last = str(state["messages"][-1].content) if state["messages"] else ""
        try:
            resp = await router_llm.ainvoke([
                SystemMessage(content=ROUTER_PROMPT),
                HumanMessage(content=last[:2000]),
            ])
            text = resp.content if isinstance(resp.content, str) else str(resp.content)
            agent = parse_route(text, last)
        except Exception:
            agent = parse_route("", last)
        return {"agent": agent}

    def make_node(name: str):
        async def node(state: AgentState):
            prompt = build_system_prompt(name, state.get("profile") or {}, state.get("memories") or [])
            sub = create_react_agent(llm, toolsets[name], prompt=prompt)
            res = await sub.ainvoke({"messages": state["messages"]})
            return {"messages": res["messages"]}
        return node

    graph = StateGraph(AgentState)
    graph.add_node("router", router)
    for name in AGENT_LABELS:
        graph.add_node(name, make_node(name))
    graph.add_edge(START, "router")
    graph.add_conditional_edges(
        "router",
        lambda s: s.get("agent") if s.get("agent") in AGENT_LABELS else "coach",
        {name: name for name in AGENT_LABELS},
    )
    for name in AGENT_LABELS:
        graph.add_edge(name, END)
    return graph.compile()
