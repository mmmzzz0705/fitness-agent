"""Agent 工具集合：按领域 Agent 划分工具集，工具内部回调 Spring /internal 或本地 Qdrant。"""
import json

from langchain_core.tools import tool

from . import rag, spring_client

MAX_LEN = 5000

TOOLSETS: dict[str, list[str]] = {
    "plan": ["get_workout_history", "get_stats_overview", "search_exercises", "search_knowledge", "create_training_plan"],
    "analyst": ["get_workout_history", "get_workout_detail", "get_stats_overview", "get_stats_pr", "get_muscle_distribution"],
    "nutrition": ["get_diet_summary", "log_diet", "search_knowledge"],
    "coach": ["search_knowledge", "search_exercises", "get_workout_history", "get_stats_overview", "get_stats_pr"],
    "chat": [],
}


def _dumps(data) -> str:
    text = json.dumps(data, ensure_ascii=False, default=str)
    return text if len(text) <= MAX_LEN else text[:MAX_LEN] + "...(已截断)"


def build_tools(user_id: int) -> dict:
    uid = user_id

    @tool
    def get_workout_history(days: int = 30) -> str:
        """查询用户最近 days 天的训练记录（训练名称、开始时间、时长、总容量、状态）。"""
        days = max(1, min(int(days), 365))
        return _dumps(spring_client.get(f"/internal/users/{uid}/workouts", {"days": days}))

    @tool
    def get_workout_detail(workout_id: int) -> str:
        """查询某一次训练的全部组记录（动作名、重量 kg、次数、RPE）。"""
        return _dumps(spring_client.get(f"/internal/users/{uid}/workouts/{int(workout_id)}"))

    @tool
    def get_stats_overview(range: str = "30d") -> str:
        """查询训练统计概览：训练次数、总容量、总时长、总组数。range 取 7d / 30d / 90d / all。"""
        return _dumps(spring_client.get(f"/internal/users/{uid}/stats/overview", {"range": range}))

    @tool
    def get_stats_pr() -> str:
        """查询各动作的个人最佳（PR）：最佳重量、次数、日期。"""
        return _dumps(spring_client.get(f"/internal/users/{uid}/stats/pr"))

    @tool
    def get_muscle_distribution(range: str = "30d") -> str:
        """查询各肌群的训练容量与组数分布。range 取 7d / 30d / 90d / all。"""
        return _dumps(spring_client.get(f"/internal/users/{uid}/stats/muscle-distribution", {"range": range}))

    @tool
    def search_exercises(keyword: str, limit: int = 10) -> str:
        """按中文或英文关键词搜索动作库，返回动作 id、中文名、大类/子类肌群、器械。用于给训练计划挑选动作。"""
        return _dumps(spring_client.get("/internal/exercises", {"keyword": keyword, "limit": max(1, min(int(limit), 20))}))

    @tool
    def get_diet_summary(date: str = "") -> str:
        """查询某天的饮食汇总（热量、蛋白/碳水/脂肪、按餐次分组的记录）。date 格式 YYYY-MM-DD，留空表示今天。"""
        params = {"date": date} if date else None
        return _dumps(spring_client.get(f"/internal/users/{uid}/diets/summary", params))

    @tool
    def create_training_plan(name: str, goal: str, weeks: int, description: str, days_json: str) -> str:
        """创建一份训练计划（保存为草稿）。

        days_json 必须是 JSON 数组字符串，元素格式：
        {"dayIndex": 1, "title": "推日", "isRest": false, "exercises": [{"exerciseId": 123, "targetSets": 4, "targetReps": "8-12"}]}
        exerciseId 必须来自 search_exercises 的返回结果，不要自己编造。
        """
        try:
            days = json.loads(days_json)
            if not isinstance(days, list):
                raise ValueError("days_json 必须是数组")
        except Exception as e:
            return f"参数 days_json 解析失败: {e}。请传入合法的 JSON 数组字符串。"
        payload = {
            "name": name,
            "goal": goal,
            "weeks": int(weeks) if weeks else None,
            "description": description or None,
            "days": days,
        }
        return _dumps(spring_client.post(f"/internal/users/{uid}/plans", payload))

    @tool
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
    def search_knowledge(query: str, top_k: int = 4) -> str:
        """检索健身知识库（RAG）：动作库要领 + 营养/训练科学知识，返回最相关的片段。回答动作怎么做、训练方法、饮食营养问题时先查这里。"""
        try:
            hits = rag.search_knowledge(query, max(1, min(int(top_k or 4), 8)))
            return _dumps(hits)
        except Exception as e:
            return f"知识库检索失败: {e}"

    all_tools = [
        get_workout_history,
        get_workout_detail,
        get_stats_overview,
        get_stats_pr,
        get_muscle_distribution,
        search_exercises,
        get_diet_summary,
        create_training_plan,
        log_diet,
        search_knowledge,
    ]
    return {t.name: t for t in all_tools}


def get_tools(agent_name: str, user_id: int) -> list:
    all_tools = build_tools(user_id)
    return [all_tools[n] for n in TOOLSETS.get(agent_name, []) if n in all_tools]
