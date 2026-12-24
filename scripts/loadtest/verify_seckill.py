"""秒杀压测验收：解析 JMeter JTL + 校验 MySQL / Redis 最终一致性，输出结论与 Markdown 报告。

用法：
  agent-python/.venv/Scripts/python.exe scripts/loadtest/verify_seckill.py \
      --jtl scripts/loadtest/data/seckill-result.jtl

可选参数：
  --run      压测上下文（默认 scripts/loadtest/data/seckill-run.json）
  --report   Markdown 报告输出路径（默认 scripts/loadtest/data/seckill-verify-report.md）
  --p99      P99 阈值（毫秒，默认 500）
  --wait     等待异步建单/outbox 收敛的最长秒数（默认 30）

环境变量：MYSQL_HOST/MYSQL_PORT/MYSQL_USER/MYSQL_PASSWORD/MYSQL_DB、REDIS_HOST/REDIS_PORT
"""
import argparse
import csv
import datetime
import os
import sys
import time
from collections import Counter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import lt_common as lt

CHECKS = []


def check(name, passed, detail="", hard=True):
    CHECKS.append({"name": name, "passed": bool(passed), "detail": str(detail), "hard": hard})
    tag = "PASS" if passed else ("FAIL" if hard else "WARN")
    print(f"  [{tag}] {name}" + (f"  ({detail})" if detail != "" else ""))


def parse_jtl(path):
    rows = []
    with open(path, encoding="utf-8", newline="") as f:
        reader = csv.DictReader(f)
        for r in reader:
            rows.append(r)
    return rows


def jtl_summary(rows):
    elapsed = [int(r["elapsed"]) for r in rows if r.get("elapsed")]
    codes = Counter(r.get("responseCode", "") for r in rows)
    biz = Counter(r.get("bizCode", "") for r in rows)
    success_flag = Counter(str(r.get("success", "")).lower() for r in rows)
    status_dist = Counter(r.get("orderStatus", "") for r in rows if r.get("bizCode") == "0")
    ts = [int(r["timeStamp"]) for r in rows if r.get("timeStamp")]
    end = max((int(r["timeStamp"]) + int(r["elapsed"]) for r in rows if r.get("timeStamp") and r.get("elapsed")),
              default=0)
    duration = (end - min(ts)) / 1000.0 if ts else 0.0
    total = len(rows)
    return {
        "total": total,
        "duration": duration,
        "throughput": (total / duration) if duration > 0 else 0.0,
        "avg": (sum(elapsed) / len(elapsed)) if elapsed else 0.0,
        "p50": lt.percentile(elapsed, 50),
        "p90": lt.percentile(elapsed, 90),
        "p95": lt.percentile(elapsed, 95),
        "p99": lt.percentile(elapsed, 99),
        "max": max(elapsed) if elapsed else 0,
        "codes": codes,
        "biz": biz,
        "success_flag": success_flag,
        "status_dist": status_dist,
    }


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--jtl", required=True)
    ap.add_argument("--run", default=os.path.join(lt.DATA_DIR, "seckill-run.json"))
    ap.add_argument("--report", default=os.path.join(lt.DATA_DIR, "seckill-verify-report.md"))
    ap.add_argument("--p99", type=float, default=500.0)
    ap.add_argument("--wait", type=int, default=30)
    args = ap.parse_args()

    run = lt.read_json(args.run)
    stock = int(run["stock"])
    users = int(run["users"])
    item_id = int(run["itemId"])
    started_at = run["startedAt"]

    rows = parse_jtl(args.jtl)
    s = jtl_summary(rows)

    conn = lt.mysql_conn()
    redis = lt.RedisClient()

    def q(sql, params=()):
        with conn.cursor() as cur:
            cur.execute(sql, params)
            return cur.fetchall()

    def scalar(sql, params=(), default=0):
        rows_ = q(sql, params)
        if not rows_ or rows_[0][0] is None:
            return default
        return rows_[0][0]

    winners = [r for r in rows if r.get("bizCode") == "0"]
    expected_created = min(stock, len(winners))

    # ---------- 1. 等待异步链路收敛（建单 / 对账 / outbox） ----------
    def settled():
        created = scalar("SELECT COUNT(*) FROM mall_seckill_record WHERE item_id=%s AND status='CREATED'", (item_id,))
        reserved = scalar("SELECT COUNT(*) FROM mall_seckill_record WHERE item_id=%s AND status='RESERVED'", (item_id,))
        pending = scalar("SELECT COUNT(*) FROM mall_outbox WHERE status='PENDING' AND created_at >= %s", (started_at,))
        return created >= expected_created and reserved == 0 and pending == 0

    wait_start = time.time()
    lt.wait_until(settled, timeout=args.wait, interval=1.0)
    settle_seconds = time.time() - wait_start

    # ---------- 2. JTL 指标 ----------
    total_5xx = sum(v for k, v in s["codes"].items() if k.startswith("5"))
    unexpected = sum(v for k, v in s["success_flag"].items() if k != "true")
    rate_limited = s["biz"].get("429", 0)
    win_count = len(winners)

    # ---------- 3. DB / Redis 不变量 ----------
    rec_total = scalar("SELECT COUNT(*) FROM mall_seckill_record WHERE item_id=%s", (item_id,))
    rec_created = scalar("SELECT COUNT(*) FROM mall_seckill_record WHERE item_id=%s AND status='CREATED'", (item_id,))
    rec_reserved = scalar("SELECT COUNT(*) FROM mall_seckill_record WHERE item_id=%s AND status='RESERVED'", (item_id,))
    rec_cancelled = scalar("SELECT COUNT(*) FROM mall_seckill_record WHERE item_id=%s AND status='CANCELLED'",
                           (item_id,))
    rec_users = scalar("SELECT COUNT(DISTINCT user_id) FROM mall_seckill_record WHERE item_id=%s", (item_id,))
    dup_users = q("SELECT user_id, COUNT(*) c FROM mall_seckill_record WHERE item_id=%s "
                  "GROUP BY user_id HAVING c > 1", (item_id,))
    order_count = scalar(
        "SELECT COUNT(*) FROM mall_order o JOIN mall_seckill_record r ON r.order_no = o.order_no "
        "WHERE r.item_id=%s AND o.order_type='SECKILL'", (item_id,))
    order_users = scalar(
        "SELECT COUNT(DISTINCT o.user_id) FROM mall_order o JOIN mall_seckill_record r ON r.order_no = o.order_no "
        "WHERE r.item_id=%s AND o.order_type='SECKILL'", (item_id,))
    order_nos = {r[0] for r in q(
        "SELECT o.order_no FROM mall_order o JOIN mall_seckill_record r ON r.order_no = o.order_no "
        "WHERE r.item_id=%s AND o.order_type='SECKILL'", (item_id,))}
    sold = int(scalar("SELECT sold FROM mall_seckill_item WHERE id=%s", (item_id,)))
    flow_count = scalar("SELECT COUNT(*) FROM mall_stock_flow WHERE biz_type='SECKILL_DEDUCT' AND item_id=%s",
                        (item_id,))
    flow_sum = scalar("SELECT COALESCE(SUM(change_qty), 0) FROM mall_stock_flow "
                      "WHERE biz_type='SECKILL_DEDUCT' AND item_id=%s", (item_id,))
    pay_rows = q("SELECT DISTINCT o.pay_amount FROM mall_order o JOIN mall_seckill_record r "
                 "ON r.order_no = o.order_no WHERE r.item_id=%s AND o.order_type='SECKILL'", (item_id,))
    seckill_price = float(scalar("SELECT seckill_price FROM mall_seckill_item WHERE id=%s", (item_id,)))
    goods = round(seckill_price, 2)
    expected_pay = round(goods if goods >= 99.0 else goods + 8.0, 2)

    pending_outbox = scalar("SELECT COUNT(*) FROM mall_outbox WHERE status='PENDING' AND created_at >= %s",
                            (started_at,))
    failed_outbox = scalar("SELECT COUNT(*) FROM mall_outbox WHERE status='FAILED' AND created_at >= %s",
                           (started_at,))

    redis_stock_raw = redis.get(f"mall:seckill:stock:{item_id}")
    redis_stock = int(redis_stock_raw) if redis_stock_raw is not None else -1
    redis_users = int(redis.hlen(f"mall:seckill:user:{item_id}") or 0)

    # 每个成功请求的结果 key 必须指向已生成订单
    result_checked = 0
    result_ok = 0
    for r in winners:
        rid = r.get("requestId", "")
        if not rid:
            continue
        result_checked += 1
        val = redis.get(f"mall:seckill:result:{rid}")
        if val and val in order_nos:
            result_ok += 1

    # ---------- 4. 断言 ----------
    print("\n== JTL 指标 ==")
    print(f"  样本 {s['total']} / 成功响应(code=0) {win_count} / 429 限流 {rate_limited} / 5xx {total_5xx}")
    print(f"  耗时 总时长 {s['duration']:.2f}s 吞吐 {s['throughput']:.1f}/s 平均 {s['avg']:.0f}ms "
          f"P50 {s['p50']:.0f}ms P95 {s['p95']:.0f}ms P99 {s['p99']:.0f}ms 最大 {s['max']}ms")
    print(f"  响应码分布 {dict(s['codes'])}  业务码分布 {dict(s['biz'])}")

    print("\n== 验收检查 ==")
    check("压测样本数 = 线程数", s["total"] == users, f"{s['total']} / {users}")
    check("5xx 响应数为 0", total_5xx == 0, total_5xx)
    check("无 JMeter 判定的非预期响应", unexpected == 0, unexpected)
    check("压测期间无限流(429=0)", rate_limited == 0,
          f"{rate_limited}（若 >0 说明后端限流未关闭/阈值过低，本次压测无效）")
    check("抢购成功数 = 活动库存（不多不少）", win_count == stock, f"{win_count} / {stock}")
    check("成功响应均为 QUEUED 排队", set(s["status_dist"].keys()) <= {"QUEUED"}, dict(s["status_dist"]))
    check(f"P99 < {args.p99:.0f}ms", s["p99"] < args.p99, f"{s['p99']:.0f}ms")

    check("DB 秒杀订单数 = 活动库存", order_count == stock, f"{order_count} / {stock}")
    check("DB 下单用户去重数 = 活动库存", order_users == stock, f"{order_users} / {stock}")
    check("同一用户无重复下单", len(dup_users) == 0, f"{len(dup_users)} 个用户重复")
    check("预扣记录总数 = 成功请求数（无多余预扣）", rec_total == win_count, f"{rec_total} / {win_count}")
    check("预扣记录全部为 CREATED", rec_created == expected_created, f"{rec_created} / {expected_created}")
    check("无 RESERVED 残留", rec_reserved == 0, rec_reserved)
    check("无 CANCELLED 补偿记录", rec_cancelled == 0, rec_cancelled)
    check("DB sold = 活动库存", sold == stock, f"{sold} / {stock}")
    check("库存流水条数 = 活动库存", flow_count == stock, f"{flow_count} / {stock}")
    check("库存流水合计 = -活动库存", int(flow_sum) == -stock, flow_sum)
    check("秒杀订单实付金额正确", pay_rows and all(abs(float(p[0]) - expected_pay) < 0.005 for p in pay_rows),
          f"期望 {expected_pay:.2f}，实际 {[str(p[0]) for p in pay_rows]}")
    check("Redis 剩余库存 = 0", redis_stock == 0, redis_stock_raw)
    check("Redis 已购用户数 = 活动库存", redis_users == stock, f"{redis_users} / {stock}")
    check("库存不变量 Redis + sold + RESERVED = 活动库存",
          redis_stock + sold + rec_reserved == stock, f"{redis_stock}+{sold}+{rec_reserved} vs {stock}")
    check("outbox 无 PENDING 残留", pending_outbox == 0, pending_outbox)
    check("outbox 无 FAILED 事件", failed_outbox == 0, failed_outbox)
    check("成功请求的异步结果均指向已生成订单", result_checked == win_count and result_ok == result_checked,
          f"{result_ok} / {result_checked}")
    check("异步链路收敛时间 ≤ 等待上限", settle_seconds <= args.wait, f"{settle_seconds:.1f}s")

    hard_failed = [c for c in CHECKS if not c["passed"] and c["hard"]]
    passed = len([c for c in CHECKS if c["passed"]])
    print(f"\n结果：{passed}/{len(CHECKS)} 项通过" + ("" if not hard_failed else f"，{len(hard_failed)} 项失败"))

    # ---------- 5. Markdown 报告 ----------
    lines = []
    lines.append("# 秒杀压测验收报告")
    lines.append("")
    lines.append(f"- 生成时间：{datetime.datetime.now():%Y-%m-%d %H:%M:%S}")
    lines.append(f"- 场次：`{run.get('sessionName')}`（sessionId={run['sessionId']}，itemId={item_id}，"
                 f"库存 {stock}，每人限购 {run.get('limitPerUser', 1)}）")
    lines.append(f"- 场景：{users} 并发抢 {stock} 件；JTL：`{os.path.basename(args.jtl)}`")
    lines.append(f"- 结论：**{'通过' if not hard_failed else '未通过'}**（{passed}/{len(CHECKS)} 项）")
    lines.append("")
    lines.append("## 性能指标")
    lines.append("")
    lines.append("| 指标 | 数值 |")
    lines.append("|---|---|")
    lines.append(f"| 样本数 | {s['total']} |")
    lines.append(f"| 抢购成功（QUEUED） | {win_count} |")
    lines.append(f"| 业务失败（409/400） | {sum(v for k, v in s['biz'].items() if k in ('400', '409'))} |")
    lines.append(f"| 限流（429） | {rate_limited} |")
    lines.append(f"| 5xx | {total_5xx} |")
    lines.append(f"| 总耗时 | {s['duration']:.2f} s |")
    lines.append(f"| 吞吐量 | {s['throughput']:.1f} req/s |")
    lines.append(f"| 平均 / P50 / P95 / P99 / 最大 | {s['avg']:.0f} / {s['p50']:.0f} / {s['p95']:.0f} / "
                 f"{s['p99']:.0f} / {s['max']} ms |")
    lines.append(f"| 响应码分布 | `{dict(s['codes'])}` |")
    lines.append(f"| 业务码分布 | `{dict(s['biz'])}` |")
    lines.append("")
    lines.append("## 一致性校验")
    lines.append("")
    lines.append("| 检查项 | 结果 | 详情 |")
    lines.append("|---|---|---|")
    for c in CHECKS:
        lines.append(f"| {c['name']} | {'✅' if c['passed'] else '❌'} | {c['detail']} |")
    lines.append("")
    lines.append("## 关键数据")
    lines.append("")
    lines.append(f"- 秒杀订单数：{order_count}，去重用户数：{order_users}，重复下单用户：{len(dup_users)}")
    lines.append(f"- `mall_seckill_item.sold`：{sold}；Redis 剩余库存：{redis_stock_raw}；Redis 已购用户数：{redis_users}")
    lines.append(f"- 库存流水 `SECKILL_DEDUCT`：{flow_count} 条，合计 {flow_sum}")
    lines.append(f"- 异步收敛耗时：{settle_seconds:.1f}s；outbox PENDING={pending_outbox}，FAILED={failed_outbox}")
    lines.append("")
    with open(args.report, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines))
    print(f"报告已写入：{args.report}")

    conn.close()
    redis.close()
    sys.exit(0 if not hard_failed else 1)


if __name__ == "__main__":
    main()
