"""Agent 工具集合：按领域 Agent 划分工具集，工具内部回调 Spring /internal 或本地 Qdrant。

P0 调整：
- 动作搜索返回紧凑行（id | 名称 | 大类/子类 | 器械），limit ≤ 8，避免 5000 字符 JSON 撑爆上下文
- 多词关键词由后端拆词匹配；支持 body_part / equipment 过滤
- 新增 get_exercises_for_plan / list_plans / get_plan / update_training_plan / activate_training_plan /
  log_workout / get_body_metrics
- 每个请求工具调用总次数硬上限 MAX_TOOL_CALLS
"""
import functools
import json
from datetime import date, timedelta

from langchain_core.tools import tool

from . import rag, spring_client

MAX_LEN = 5000
SEARCH_MAX_LEN = 1500
MAX_TOOL_CALLS = 12

TOOLSETS: dict[str, list[str]] = {
    "plan": [
        "get_workout_history", "get_stats_overview", "get_exercises_for_plan", "search_exercises",
        "search_knowledge", "list_plans", "get_plan", "create_training_plan",
        "update_training_plan", "activate_training_plan",
    ],
    "analyst": [
        "get_workout_history", "get_workout_detail", "get_stats_overview", "get_stats_pr",
        "get_muscle_distribution", "get_body_metrics",
    ],
    "nutrition": ["get_diet_summary", "log_diet", "search_knowledge", "get_body_metrics"],
    "coach": [
        "search_knowledge", "search_exercises", "get_workout_history", "get_stats_overview",
        "get_stats_pr", "log_workout", "get_body_metrics",
    ],
    "chat": [],
}

BODY_PART_ALIASES = {
    "胸": "胸", "胸部": "胸",
    "背": "背", "背部": "背",
    "肩": "肩", "肩部": "肩",
    "手臂": "手臂", "胳膊": "手臂", "二头": "手臂", "三头": "手臂", "肱二头": "手臂", "肱三头": "手臂",
    "腿": "腿臀", "腿臀": "腿臀", "腿部": "腿臀", "臀": "腿臀", "臀部": "腿臀", "下肢": "腿臀",
    "核心": "核心", "腹": "核心", "腹部": "核心",
    "有氧": "有氧",
}


def _dumps(data, max_len: int = MAX_LEN) -> str:
    text = json.dumps(data, ensure_ascii=False, default=str)
    return text if len(text) <= max_len else text[:max_len] + "...(已截断)"


def _compact_exercises(rows) -> str:
    if not isinstance(rows, list):
        return _dumps(rows, SEARCH_MAX_LEN)
    lines = []
    for r in rows:
        bp = r.get("bodyPart") or r.get("primaryMuscle") or ""
        sub = r.get("subMuscle") or ""
        muscle = f"{bp}/{sub}" if sub else bp
        equip = r.get("equipment") or ""
        lines.append(f"{r.get('id')} | {r.get('name')} | {muscle} | {equip}")
    text = "\n".join(lines) if lines else "未找到匹配动作，请更换关键词或按大类（胸/背/肩/手臂/腿臀/核心/有氧）检索"
    return text[:SEARCH_MAX_LEN]


def _split_multi(text: str) -> list[str]:
    parts = []
    for p in str(text or "").replace("，", ",").replace("、", ",").replace(" ", ",").split(","):
        p = p.strip()
        if p:
            parts.append(p)
    return parts


def _parse_days(days_json: str):
    try:
        days = json.loads(days_json)
        if not isinstance(days, list):
            raise ValueError("days_json 必须是数组")
        return days, None
    except Exception as e:  # noqa: BLE001
        return None, f"参数 days_json 解析失败: {e}。请传入合法的 JSON 数组字符串，不要包 markdown 代码块。"


def _compact_plan_detail(detail: dict) -> str:
    if not isinstance(detail, dict):
        return _dumps(detail)
    plan = detail.get("plan") or {}
    days = detail.get("days") or []
    lines = [
        f"计划 #{plan.get('id')} 《{plan.get('name')}》 状态:{plan.get('status')} 目标:{plan.get('goal') or '-'} 周期:{plan.get('weeks') or '-'}周",
    ]
    for d in days:
        head = f"D{d.get('dayIndex')} {d.get('title') or ''}{'（休息）' if d.get('isRest') else ''}"
        exs = d.get("exercises") or []
        if exs:
            items = [
                f"{e.get('exerciseName') or '?'}({e.get('exerciseId')}) {e.get('targetSets')}×{e.get('targetReps') or '-'}"
                for e in exs
            ]
            head += "：" + "，".join(items)
        lines.append(head)
    return "\n".join(lines)[:4000]


def build_tools(user_id: int) -> dict:
    uid = user_id
    counter = {"n": 0}

    def _guarded(fn):
        @functools.wraps(fn)
        def wrapper(*args, **kwargs):
            counter["n"] += 1
            if counter["n"] > MAX_TOOL_CALLS:
                return "已达本轮工具调用上限，请基于已有信息直接给出最终回答。"
            return fn(*args, **kwargs)
        return wrapper

    @tool
    @_guarded
    def get_workout_history(days: int = 30) -> str:
        """查询用户最近 days 天的训练记录（训练名称、开始时间、时长、总容量、状态）。"""
        days = max(1, min(int(days), 365))
        return _dumps(spring_client.get(f"/internal/users/{uid}/workouts", {"days": days}))

    @tool
    @_guarded
    def get_workout_detail(workout_id: int) -> str:
        """查询某一次训练的全部组记录（动作名、重量 kg、次数、RPE）。"""
        return _dumps(spring_client.get(f"/internal/users/{uid}/workouts/{int(workout_id)}"))

    @tool
    @_guarded
    def get_stats_overview(range: str = "30d") -> str:
        """查询训练统计概览：训练次数、总容量、总时长、总组数。range 取 7d / 30d / 90d / all。"""
        return _dumps(spring_client.get(f"/internal/users/{uid}/stats/overview", {"range": range}))

    @tool
    @_guarded
    def get_stats_pr() -> str:
        """查询各动作的个人最佳（PR）：最佳重量、次数、日期、1RM 估算。"""
        return _dumps(spring_client.get(f"/internal/users/{uid}/stats/pr"))

    @tool
    @_guarded
    def get_muscle_distribution(range: str = "30d") -> str:
        """查询各肌群的训练容量与组数分布。range 取 7d / 30d / 90d / all。"""
        return _dumps(spring_client.get(f"/internal/users/{uid}/stats/muscle-distribution", {"range": range}))

    @tool
    @_guarded
    def search_exercises(keyword: str = "", body_part: str = "", equipment: str = "", limit: int = 8) -> str:
        """按关键词/大类/器械搜索动作库，返回紧凑行：id | 名称 | 大类/子类 | 器械。
        keyword 可为中文动作名（支持空格分词，如"哑铃 卧推"）；body_part 取 胸/背/肩/手臂/腿臀/核心/有氧。"""
        params = {"limit": max(1, min(int(limit or 8), 8))}
        if keyword and keyword.strip():
            params["keyword"] = keyword.strip()
        if body_part and body_part.strip():
            params["bodyPart"] = BODY_PART_ALIASES.get(body_part.strip(), body_part.strip())
        if equipment and equipment.strip():
            params["equipment"] = equipment.strip()
        rows = spring_client.get("/internal/exercises", params)
        return _compact_exercises(rows)

    @tool
    @_guarded
    def get_exercises_for_plan(body_parts: str) -> str:
        """一次获取制定计划所需的候选动作，按肌群分组返回（每类最多 6 个，紧凑行）。
        body_parts 用逗号分隔，如 "胸,背,肩,手臂,腿臀,核心"。制定计划时优先调用本工具。"""
        groups = []
        for raw in _split_multi(body_parts):
            bp = BODY_PART_ALIASES.get(raw, raw)
            try:
                rows = spring_client.get("/internal/exercises", {"bodyPart": bp, "limit": 6})
            except Exception as e:  # noqa: BLE001
                groups.append(f"【{bp}】查询失败: {e}")
                continue
            groups.append(f"【{bp}】\n" + _compact_exercises(rows))
        return "\n".join(groups)[:2400]

    @tool
    @_guarded
    def list_plans() -> str:
        """列出用户已有的训练计划（id、名称、目标、周期、状态）。修改已有计划前先调用。"""
        plans = spring_client.get(f"/internal/users/{uid}/plans")
        if not isinstance(plans, list):
            return _dumps(plans)
        lines = [
            f"{p.get('id')} | {p.get('name')} | 目标:{p.get('goal') or '-'} | {p.get('weeks') or '-'}周 | {p.get('status')}"
            for p in plans
        ]
        return "\n".join(lines) if lines else "还没有训练计划"

    @tool
    @_guarded
    def get_plan(plan_id: int) -> str:
        """查看某个计划的完整内容（每天的动作、组数、次数、目标重量）。"""
        detail = spring_client.get(f"/internal/users/{uid}/plans/{int(plan_id)}")
        return _compact_plan_detail(detail)

    @tool
    @_guarded
    def create_training_plan(name: str, goal: str, weeks: int, description: str, days_json: str) -> str:
        """创建一份训练计划（保存为草稿）。

        days_json 必须是 JSON 数组字符串，元素格式：
        {"dayIndex": 1, "title": "推日", "isRest": false, "exercises": [{"exerciseId": 123, "targetSets": 4, "targetReps": "8-12"}]}
        exerciseId 必须来自 search_exercises / get_exercises_for_plan 的返回结果，不要编造。
        """
        days, err = _parse_days(days_json)
        if err:
            return err
        payload = {
            "name": name,
            "goal": goal,
            "weeks": int(weeks) if weeks else None,
            "description": description or None,
            "days": days,
        }
        return _dumps(spring_client.post(f"/internal/users/{uid}/plans", payload))

    @tool
    @_guarded
    def update_training_plan(plan_id: int, name: str, goal: str, weeks: int, description: str, days_json: str) -> str:
        """全量更新已有训练计划（保留原计划 id，days 会被新内容覆盖）。修改已有计划时使用，不要重复创建。"""
        days, err = _parse_days(days_json)
        if err:
            return err
        payload = {
            "name": name,
            "goal": goal,
            "weeks": int(weeks) if weeks else None,
            "description": description or None,
            "days": days,
        }
        return _dumps(spring_client.put(f"/internal/users/{uid}/plans/{int(plan_id)}", payload))

    @tool
    @_guarded
    def activate_training_plan(plan_id: int) -> str:
        """把指定计划设为当前激活计划。"""
        return _dumps(spring_client.post(f"/internal/users/{uid}/plans/{int(plan_id)}/activate", {}))

    @tool
    @_guarded
    def get_diet_summary(date_str: str = "") -> str:
        """查询某天的饮食汇总（热量、蛋白/碳水/脂肪、按餐次分组的记录）。date_str 格式 YYYY-MM-DD，留空表示今天。"""
        params = {"date": date_str} if date_str else None
        return _dumps(spring_client.get(f"/internal/users/{uid}/diets/summary", params))

    @tool
    @_guarded
    def log_diet(meal_type: str, food_name: str, amount: float, calories: float,
                 protein_g: float = 0, carbs_g: float = 0, fat_g: float = 0) -> str:
        """记录一条饮食。meal_type 取 BREAKFAST / LUNCH / DINNER / SNACK；amount 为份数；
        calories 为该份对应的总热量 kcal，protein_g/carbs_g/fat_g 为总克数。"""
        payload = {
            "mealType": meal_type,
            "foodName": food_name,
            "amount": float(amount),
            "calories": float(calories),
            "proteinG": float(protein_g),
            "carbsG": float(carbs_g),
            "fatG": float(fat_g),
        }
        return _dumps(spring_client.post(f"/internal/users/{uid}/diets", payload))

    @tool
    @_guarded
    def log_workout(name: str, exercises_json: str) -> str:
        """记录一次已完成的训练并结束。exercises_json 为 JSON 数组字符串：
        [{"exerciseId": 123, "sets": [{"weightKg": 60, "reps": 10, "rpe": 8, "isWarmup": false}]}]
        exerciseId 必须先通过 search_exercises 确认，不要编造。"""
        try:
            exercises = json.loads(exercises_json)
            if not isinstance(exercises, list) or not exercises:
                raise ValueError("exercises_json 必须是非空数组")
        except Exception as e:  # noqa: BLE001
            return f"参数 exercises_json 解析失败: {e}。请传入合法的 JSON 数组字符串。"
        return _dumps(spring_client.post(f"/internal/users/{uid}/workouts/quick-log",
                                         {"name": name, "exercises": exercises}))

    @tool
    @_guarded
    def get_body_metrics(days: int = 90) -> str:
        """查询最近 days 天的体重/体脂记录与变化趋势（最新值、区间变化、近期明细）。"""
        days = max(7, min(int(days or 90), 365))
        rows = spring_client.get(f"/internal/users/{uid}/metrics")
        if not isinstance(rows, list):
            return _dumps(rows)
        since = (date.today() - timedelta(days=days)).isoformat()
        rows = [r for r in rows if str(r.get("recordDate") or "") >= since]
        if not rows:
            return "暂无体重/体脂记录"
        weights = [float(r["weightKg"]) for r in rows if r.get("weightKg") is not None]
        fats = [float(r["bodyFatPct"]) for r in rows if r.get("bodyFatPct") is not None]
        summary = {
            "records": len(rows),
            "latestWeightKg": weights[-1] if weights else None,
            "weightChangeKg": round(weights[-1] - weights[0], 1) if len(weights) > 1 else 0,
            "latestBodyFatPct": fats[-1] if fats else None,
            "bodyFatChangePct": round(fats[-1] - fats[0], 1) if len(fats) > 1 else 0,
        }
        detail = [f"{r.get('recordDate')} {r.get('weightKg') or '-'}kg / {r.get('bodyFatPct') or '-'}%"
                  for r in rows[-20:]]
        return _dumps({**summary, "recent": detail}, 2500)

    @tool
    @_guarded
    def search_knowledge(query: str, top_k: int = 5) -> str:
        """检索健身知识库（RAG）：动作库要领 + 专业知识（训练原则/动作技术/营养/补剂/恢复/伤病与安全/特殊人群/体重管理/常见误区）。
        回答动作怎么做、训练方法、饮食营养、补剂、恢复、伤病替代动作、特殊人群训练等问题前先查这里，返回片段含 ref 来源。"""
        try:
            hits = rag.search_knowledge(query, max(1, min(int(top_k or 5), 6)))
            return _dumps(hits, 2500)
        except Exception as e:  # noqa: BLE001
            return f"知识库暂不可用（{e}），请直接基于通用健身常识谨慎回答，并说明未检索到资料。"

    all_tools = [
        get_workout_history,
        get_workout_detail,
        get_stats_overview,
        get_stats_pr,
        get_muscle_distribution,
        search_exercises,
        get_exercises_for_plan,
        list_plans,
        get_plan,
        create_training_plan,
        update_training_plan,
        activate_training_plan,
        get_diet_summary,
        log_diet,
        log_workout,
        get_body_metrics,
        search_knowledge,
    ]
    return {t.name: t for t in all_tools}


def get_tools(agent_name: str, user_id: int) -> list:
    all_tools = build_tools(user_id)
    return [all_tools[n] for n in TOOLSETS.get(agent_name, []) if n in all_tools]
