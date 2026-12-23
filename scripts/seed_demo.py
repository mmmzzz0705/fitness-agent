"""一键写入演示数据：demo 账号 + 画像 + 2 次训练 + 计划 + 饮食 + 体重。

用法（后端已启动）：
  agent-python/.venv/Scripts/python.exe scripts/seed_demo.py
可选环境变量：BASE_URL（默认 http://localhost:8080）
"""
import os
import sys

import httpx

BASE = os.environ.get("BASE_URL", "http://localhost:8080")
API = BASE + "/api/v1"
USERNAME, PASSWORD = "demo", "demo1234"


def main():
    with httpx.Client(timeout=30) as c:
        # 1) 注册或登录
        r = c.post(f"{API}/auth/register", json={"username": USERNAME, "password": PASSWORD, "nickname": "演示用户"})
        if r.status_code != 200 or r.json().get("code") != 0:
            r = c.post(f"{API}/auth/login", json={"username": USERNAME, "password": PASSWORD})
        token = r.json()["data"]["token"]
        h = {"Authorization": f"Bearer {token}"}
        print("login ok")

        # 2) 画像（含饮食目标）
        c.put(f"{API}/profile", headers=h, json={
            "goal": "增肌", "experienceLevel": "BEGINNER", "weeklyFrequency": 4,
            "heightCm": 175, "weightKg": 72.5, "equipment": "哑铃、杠铃、健身房",
            "injuries": "左膝旧伤", "preferences": "喜欢推拉腿分化",
            "dailyCalories": 2400, "proteinG": 160, "carbsG": 280, "fatG": 70,
        }).raise_for_status()

        # 3) 查动作 id
        def ex_id(keyword, fallback_name=None):
            data = c.get(f"{API}/exercises", headers=h, params={"keyword": keyword, "size": 5}).json()["data"]["list"]
            for e in data:
                if fallback_name is None or e["name"] == fallback_name:
                    return e["id"]
            return data[0]["id"] if data else None

        bench = ex_id("杠铃卧推")
        pushdown = ex_id("绳索下压")
        pullup = ex_id("引体向上")
        curl = ex_id("哑铃弯举")
        deadlift = ex_id("杠铃硬拉")
        print("exercise ids:", bench, pushdown, pullup, curl, deadlift)

        # 4) 两次训练
        def workout(name, sets):
            w = c.post(f"{API}/workouts", headers=h, json={"name": name}).json()["data"]
            for s in sets:
                c.post(f"{API}/workouts/{w['id']}/sets", headers=h, json=s).raise_for_status()
            c.post(f"{API}/workouts/{w['id']}/finish", headers=h).raise_for_status()
            return w["id"]

        w1 = workout("胸 + 三头", [
            {"exerciseId": bench, "weightKg": 60, "reps": 10, "rpe": 8},
            {"exerciseId": bench, "weightKg": 62.5, "reps": 8, "rpe": 9},
            {"exerciseId": pushdown, "weightKg": 25, "reps": 12},
        ])
        w2 = workout("背 + 二头", [
            {"exerciseId": pullup, "weightKg": 0, "reps": 8},
            {"exerciseId": pullup, "weightKg": 0, "reps": 7},
            {"exerciseId": curl, "weightKg": 12, "reps": 10},
            {"exerciseId": curl, "weightKg": 12, "reps": 10},
        ])
        print("workouts:", w1, w2)

        # 5) 计划（推拉腿）
        plan = c.post(f"{API}/plans", headers=h, json={
            "name": "推拉腿 4 周", "goal": "增肌", "weeks": 4, "description": "demo 计划",
            "days": [
                {"dayIndex": 1, "title": "推日", "exercises": [
                    {"exerciseId": bench, "targetSets": 4, "targetReps": "8-12"},
                    {"exerciseId": pushdown, "targetSets": 3, "targetReps": "10-15"},
                ]},
                {"dayIndex": 2, "title": "拉日", "exercises": [
                    {"exerciseId": pullup, "targetSets": 4, "targetReps": "8-12"},
                    {"exerciseId": curl, "targetSets": 3, "targetReps": "10-15"},
                ]},
                {"dayIndex": 3, "title": "腿日", "exercises": [
                    {"exerciseId": deadlift, "targetSets": 4, "targetReps": "6-10"},
                ]},
            ],
        }).json()["data"]
        c.post(f"{API}/plans/{plan['id']}/activate", headers=h).raise_for_status()
        print("plan:", plan["id"])

        # 6) 饮食 + 体重
        for food_kw, amount, meal in [("鸡胸肉", 2, "LUNCH"), ("米饭", 2, "LUNCH")]:
            foods = c.get(f"{API}/foods", headers=h, params={"keyword": food_kw, "size": 3}).json()["data"]["list"]
            if foods:
                c.post(f"{API}/diets", headers=h, json={
                    "mealType": meal, "foodId": foods[0]["id"], "amount": amount,
                }).raise_for_status()
        c.post(f"{API}/metrics", headers=h, json={"weightKg": 72.5, "bodyFatPct": 18.2}).raise_for_status()
        print("diet & metric ok")
        print(f"done. 登录账号：{USERNAME} / {PASSWORD}")


if __name__ == "__main__":
    try:
        main()
    except Exception as e:  # noqa: BLE001
        print("seed failed:", e)
        sys.exit(1)
