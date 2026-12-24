"""秒杀压测数据准备：创建管理员与秒杀场次 → 预热 → 注册/登录压测用户 → 生成 JMeter CSV。

每次执行都会新建一个独立秒杀场次（独立活动库存 + 新 itemId），避免历史数据干扰；
压测用户按固定前缀复用（不存在则注册，已存在则登录）。

用法：
  agent-python/.venv/Scripts/python.exe scripts/loadtest/prepare_seckill_test.py
  # 常用参数：--users 1000 --stock 100 --sku-id 1001 --base-url http://localhost:8080

产出（scripts/loadtest/data/）：
  seckill-users.csv   JMeter CSV Data Set 输入（userId,token,sessionId,itemId,pathToken,requestId）
  seckill-run.json    本次压测上下文（供 verify_seckill.py 校验）
"""
import argparse
import concurrent.futures as cf
import datetime
import os
import sys
import time
import uuid

import httpx

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import lt_common as lt

ADMIN_USER = "loadtest_admin"


def main():
    ap = argparse.ArgumentParser(description="秒杀压测数据准备")
    ap.add_argument("--users", type=int, default=1000, help="压测用户数（= JMeter 线程数）")
    ap.add_argument("--stock", type=int, default=100, help="秒杀活动库存（默认 100 件）")
    ap.add_argument("--sku-id", type=int, default=1001, help="参与秒杀的 SKU（默认 1001 乳清蛋白香草 1kg）")
    ap.add_argument("--seckill-price", default="99.00")
    ap.add_argument("--limit-per-user", type=int, default=1, help="每人限购件数（1 即一人一单）")
    ap.add_argument("--base-url", default=lt.DEFAULT_BASE)
    ap.add_argument("--prefix", default="loadtest_u")
    ap.add_argument("--password", default=lt.PASSWORD)
    ap.add_argument("--workers", type=int, default=32, help="注册/登录并发度")
    args = ap.parse_args()

    base = args.base_url
    data_dir = lt.ensure_data_dir()
    csv_path = os.path.join(data_dir, "seckill-users.csv")
    run_path = os.path.join(data_dir, "seckill-run.json")

    with httpx.Client(timeout=20) as c:
        status, body = lt.call(c, base, "GET", "/health")
        if status != 200:
            raise SystemExit(f"后端不可用：{base}/api/v1/health -> HTTP {status} {body}")

        # 1. 管理员账号（不存在则注册，并直接改库提升为 ADMIN；管理端接口按 role 校验）
        admin_token, _ = lt.login_or_register(c, base, ADMIN_USER, args.password)
        conn = lt.mysql_conn()
        try:
            with conn.cursor() as cur:
                cur.execute("UPDATE `user` SET role = 'ADMIN' WHERE username = %s", (ADMIN_USER,))
        finally:
            conn.close()

        # 2. 新建秒杀场次（立即开始，2 小时后结束）
        now = datetime.datetime.now()
        start = (now - datetime.timedelta(minutes=1)).strftime("%Y-%m-%dT%H:%M:%S")
        end = (now + datetime.timedelta(hours=2)).strftime("%Y-%m-%dT%H:%M:%S")
        session_name = "loadtest-" + now.strftime("%m%d-%H%M%S")
        sess = lt.ok(c, base, "POST", "/admin/mall/seckill/sessions", admin_token, json={
            "name": session_name,
            "startTime": start,
            "endTime": end,
            "status": 1,
            "items": [{
                "skuId": args.sku_id,
                "seckillPrice": float(args.seckill_price),
                "stock": args.stock,
                "limitPerUser": args.limit_per_user,
                "sortOrder": 1,
                "status": 1,
            }],
        })
        session_id = sess["session"]["id"]
        item_id = sess["items"][0]["id"]

        # 3. 预热：写入 Redis 活动库存并生成动态路径 token（压测期间所有用户共用同一 pathToken）
        pre = lt.ok(c, base, "POST", f"/admin/mall/seckill/items/{item_id}/preheat", admin_token)
        path_token = pre["pathToken"]
        print(f"秒杀场次 {session_id} / 活动 {item_id}（{session_name}）已预热："
              f"库存 {pre['remaining']}，pathToken={path_token}")

    # 4. 注册/登录压测用户（并发）
    started = time.time()

    def one(i):
        username = f"{args.prefix}{i:04d}"
        with httpx.Client(timeout=30) as c:
            token, user = lt.login_or_register(c, base, username, args.password)
            return user["id"], token

    with cf.ThreadPoolExecutor(max_workers=args.workers) as pool:
        results = list(pool.map(one, range(1, args.users + 1)))
    results.sort(key=lambda x: x[0])

    with open(csv_path, "w", encoding="utf-8", newline="\n") as f:
        f.write("userId,token,sessionId,itemId,pathToken,requestId\n")
        for idx, (uid, token) in enumerate(results, 1):
            request_id = "lt-" + uuid.uuid4().hex[:12] + f"-{idx:04d}"
            f.write(f"{uid},{token},{session_id},{item_id},{path_token},{request_id}\n")

    run = {
        "type": "seckill",
        "baseUrl": base,
        "sessionId": session_id,
        "sessionName": session_name,
        "itemId": item_id,
        "skuId": args.sku_id,
        "stock": args.stock,
        "limitPerUser": args.limit_per_user,
        "users": args.users,
        "pathToken": path_token,
        "prefix": args.prefix,
        "password": args.password,
        "csv": csv_path,
        "startedAt": now.strftime("%Y-%m-%d %H:%M:%S"),
        "preparedAt": datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
    }
    lt.write_json(run_path, run)
    print(f"已注册/登录 {len(results)} 个压测用户（{time.time() - started:.1f}s），写入 {csv_path}")
    print(f"压测上下文：{run_path}")
    print("\n下一步（运行 JMeter + 自动验收，详见 docs/LOADTEST.md）：")
    print("  agent-python/.venv/Scripts/python.exe scripts/loadtest/run_loadtest.py seckill --skip-prepare")


if __name__ == "__main__":
    main()
