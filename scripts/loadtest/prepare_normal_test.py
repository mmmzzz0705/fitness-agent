"""普通下单压测数据准备：注册/登录压测用户、为每人准备收货地址、记录 SKU 初始库存并生成 JMeter CSV。

用法：
  agent-python/.venv/Scripts/python.exe scripts/loadtest/prepare_normal_test.py
  # 常用参数：--users 200 --sku-id 1004 --quantity 1

产出（scripts/loadtest/data/）：
  normal-users.csv    JMeter CSV Data Set 输入（userId,token,skuId,addressId,requestId）
  normal-run.json     本次压测上下文（供 verify_normal.py 校验）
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

ADDRESS = {
    "receiver": "压测用户",
    "phone": "13800000001",
    "province": "广东省",
    "city": "深圳市",
    "district": "南山区",
    "detail": "压测地址 1 号",
    "isDefault": 1,
}


def main():
    ap = argparse.ArgumentParser(description="普通下单压测数据准备")
    ap.add_argument("--users", type=int, default=200, help="压测用户数（= JMeter 线程数）")
    ap.add_argument("--sku-id", type=int, default=1004, help="下单 SKU（默认 1004 肌酸原味 300g）")
    ap.add_argument("--quantity", type=int, default=1, help="每人购买件数")
    ap.add_argument("--base-url", default=lt.DEFAULT_BASE)
    ap.add_argument("--prefix", default="loadtest_n")
    ap.add_argument("--password", default=lt.PASSWORD)
    ap.add_argument("--workers", type=int, default=32)
    args = ap.parse_args()

    base = args.base_url
    data_dir = lt.ensure_data_dir()
    csv_path = os.path.join(data_dir, "normal-users.csv")
    run_path = os.path.join(data_dir, "normal-run.json")

    # SKU 初始库存快照（下单前）
    conn = lt.mysql_conn()
    try:
        with conn.cursor() as cur:
            cur.execute("SELECT stock, price, name FROM mall_sku WHERE id = %s", (args.sku_id,))
            row = cur.fetchone()
    finally:
        conn.close()
    if not row:
        raise SystemExit(f"SKU {args.sku_id} 不存在")
    stock_before, price, sku_name = int(row[0]), lt.d(row[1]), row[2]
    need = args.users * args.quantity
    if stock_before < need:
        raise SystemExit(f"SKU {args.sku_id}（{sku_name}）当前库存 {stock_before} 不足以支撑 {args.users} 人 × "
                         f"{args.quantity} 件，请先补库存或减少 --users")

    with httpx.Client(timeout=20) as c:
        status, body = lt.call(c, base, "GET", "/health")
        if status != 200:
            raise SystemExit(f"后端不可用：{base}/api/v1/health -> HTTP {status} {body}")

    started = time.time()

    def one(i):
        username = f"{args.prefix}{i:04d}"
        with httpx.Client(timeout=30) as c:
            token, user = lt.login_or_register(c, base, username, args.password)
            addresses = lt.ok(c, base, "GET", "/mall/addresses", token)
            if addresses:
                address_id = addresses[0]["id"]
            else:
                addr = lt.ok(c, base, "POST", "/mall/addresses", token, json=ADDRESS)
                address_id = addr["id"]
            return user["id"], token, address_id

    with cf.ThreadPoolExecutor(max_workers=args.workers) as pool:
        results = list(pool.map(one, range(1, args.users + 1)))
    results.sort(key=lambda x: x[0])

    now = datetime.datetime.now()
    with open(csv_path, "w", encoding="utf-8", newline="\n") as f:
        f.write("userId,token,skuId,addressId,requestId\n")
        for idx, (uid, token, address_id) in enumerate(results, 1):
            request_id = "nm-" + uuid.uuid4().hex[:12] + f"-{idx:04d}"
            f.write(f"{uid},{token},{args.sku_id},{address_id},{request_id}\n")

    run = {
        "type": "normal",
        "baseUrl": base,
        "skuId": args.sku_id,
        "skuName": sku_name,
        "price": str(price),
        "quantity": args.quantity,
        "users": args.users,
        "skuStockBefore": stock_before,
        "prefix": args.prefix,
        "password": args.password,
        "csv": csv_path,
        "startedAt": now.strftime("%Y-%m-%d %H:%M:%S"),
        "preparedAt": datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
    }
    lt.write_json(run_path, run)
    print(f"已准备 {len(results)} 个压测用户及收货地址（{time.time() - started:.1f}s），写入 {csv_path}")
    print(f"SKU {args.sku_id}（{sku_name}）压测前库存：{stock_before}")
    print("\n下一步（运行 JMeter + 自动验收，详见 docs/LOADTEST.md）：")
    print("  agent-python/.venv/Scripts/python.exe scripts/loadtest/run_loadtest.py normal --skip-prepare")


if __name__ == "__main__":
    main()
