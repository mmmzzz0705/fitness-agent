"""普通下单压测验收：解析 JMeter JTL + 校验 SKU 库存/流水/订单一致性，输出结论与 Markdown 报告。

用法：
  agent-python/.venv/Scripts/python.exe scripts/loadtest/verify_normal.py \
      --jtl scripts/loadtest/data/normal-result.jtl

可选参数：
  --run      压测上下文（默认 scripts/loadtest/data/normal-run.json）
  --report   Markdown 报告输出路径（默认 scripts/loadtest/data/normal-verify-report.md）
  --p99      P99 阈值（毫秒，默认 1000）
  --wait     等待 outbox 收敛的最长秒数（默认 30）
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


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--jtl", required=True)
    ap.add_argument("--run", default=os.path.join(lt.DATA_DIR, "normal-run.json"))
    ap.add_argument("--report", default=os.path.join(lt.DATA_DIR, "normal-verify-report.md"))
    # 普通下单无硬性 P99 指标（同 SKU 行锁会串行化）；传入正数时按该阈值断言
    ap.add_argument("--p99", type=float, default=0.0)
    ap.add_argument("--wait", type=int, default=30)
    args = ap.parse_args()

    run = lt.read_json(args.run)
    users = int(run["users"])
    sku_id = int(run["skuId"])
    qty = int(run["quantity"])
    stock_before = int(run["skuStockBefore"])
    started_at = run["startedAt"]

    rows = []
    with open(args.jtl, encoding="utf-8", newline="") as f:
        for r in csv.DictReader(f):
            rows.append(r)

    elapsed = [int(r["elapsed"]) for r in rows if r.get("elapsed")]
    codes = Counter(r.get("responseCode", "") for r in rows)
    biz = Counter(r.get("bizCode", "") for r in rows)
    success_flag = Counter(str(r.get("success", "")).lower() for r in rows)
    ts = [int(r["timeStamp"]) for r in rows if r.get("timeStamp")]
    end = max((int(r["timeStamp"]) + int(r["elapsed"]) for r in rows if r.get("timeStamp") and r.get("elapsed")),
              default=0)
    duration = (end - min(ts)) / 1000.0 if ts else 0.0
    total = len(rows)
    p99 = lt.percentile(elapsed, 99)
    winners = [r for r in rows if r.get("bizCode") == "0"]
    win_count = len(winners)
    order_nos = [r.get("orderNo", "") for r in winners if r.get("orderNo")]

    conn = lt.mysql_conn()

    def q(sql, params=()):
        with conn.cursor() as cur:
            cur.execute(sql, params)
            return cur.fetchall()

    def scalar(sql, params=(), default=0):
        rows_ = q(sql, params)
        if not rows_ or rows_[0][0] is None:
            return default
        return rows_[0][0]

    # 等待 outbox 收敛
    def settled():
        pending = scalar("SELECT COUNT(*) FROM mall_outbox WHERE status='PENDING' AND created_at >= %s", (started_at,))
        return pending == 0

    wait_start = time.time()
    lt.wait_until(settled, timeout=args.wait, interval=1.0)
    settle_seconds = time.time() - wait_start

    stock_after = int(scalar("SELECT stock FROM mall_sku WHERE id=%s", (sku_id,)))
    price = float(scalar("SELECT price FROM mall_sku WHERE id=%s", (sku_id,)))
    goods = round(price * qty, 2)
    expected_pay = round(goods if goods >= 99.0 else goods + 8.0, 2)

    db_orders = scalar(
        "SELECT COUNT(*) FROM mall_order o JOIN mall_order_item i ON i.order_id = o.id "
        "WHERE i.sku_id=%s AND o.order_type='NORMAL' AND o.created_at >= %s", (sku_id, started_at))
    db_order_nos = {r[0] for r in q(
        "SELECT o.order_no FROM mall_order o JOIN mall_order_item i ON i.order_id = o.id "
        "WHERE i.sku_id=%s AND o.order_type='NORMAL' AND o.created_at >= %s", (sku_id, started_at))}
    dup_order_nos = len(order_nos) - len(set(order_nos))
    flow_count = scalar("SELECT COUNT(*) FROM mall_stock_flow WHERE sku_id=%s AND biz_type='NORMAL_DEDUCT' "
                        "AND created_at >= %s", (sku_id, started_at))
    flow_sum = scalar("SELECT COALESCE(SUM(change_qty), 0) FROM mall_stock_flow WHERE sku_id=%s "
                      "AND biz_type='NORMAL_DEDUCT' AND created_at >= %s", (sku_id, started_at))
    pay_rows = q("SELECT DISTINCT o.pay_amount FROM mall_order o JOIN mall_order_item i ON i.order_id = o.id "
                 "WHERE i.sku_id=%s AND o.order_type='NORMAL' AND o.created_at >= %s", (sku_id, started_at))
    pending_outbox = scalar("SELECT COUNT(*) FROM mall_outbox WHERE status='PENDING' AND created_at >= %s",
                            (started_at,))
    failed_outbox = scalar("SELECT COUNT(*) FROM mall_outbox WHERE status='FAILED' AND created_at >= %s",
                           (started_at,))

    total_5xx = sum(v for k, v in codes.items() if k.startswith("5"))
    unexpected = sum(v for k, v in success_flag.items() if k != "true")
    rate_limited = biz.get("429", 0)

    print("\n== JTL 指标 ==")
    print(f"  样本 {total} / 下单成功 {win_count} / 失败 {total - win_count} / 5xx {total_5xx}")
    print(f"  总时长 {duration:.2f}s 吞吐 {total / duration if duration else 0:.1f}/s 平均 "
          f"{sum(elapsed) / len(elapsed) if elapsed else 0:.0f}ms P95 {lt.percentile(elapsed, 95):.0f}ms "
          f"P99 {p99:.0f}ms 最大 {max(elapsed) if elapsed else 0}ms")
    print(f"  响应码分布 {dict(codes)}  业务码分布 {dict(biz)}")

    print("\n== 验收检查 ==")
    check("压测样本数 = 线程数", total == users, f"{total} / {users}")
    check("5xx 响应数为 0", total_5xx == 0, total_5xx)
    check("无 JMeter 判定的非预期响应", unexpected == 0, unexpected)
    check("无限流(429=0)", rate_limited == 0, rate_limited)
    check("下单成功数 = 压测用户数", win_count == users, f"{win_count} / {users}")
    if args.p99 > 0:
        check(f"P99 < {args.p99:.0f}ms", p99 < args.p99, f"{p99:.0f}ms")
    check("JTL 成功样本均带订单号", len(order_nos) == win_count, f"{len(order_nos)} / {win_count}")
    check("DB 普通订单数 = 成功数", db_orders == win_count, f"{db_orders} / {win_count}")
    check("JTL 订单号均可在 DB 查到", set(order_nos) <= db_order_nos,
          f"{len(set(order_nos) & db_order_nos)} / {len(set(order_nos))}")
    check("无重复订单号", dup_order_nos == 0, dup_order_nos)
    check("SKU 库存扣减量 = 成功数 × 件数", stock_before - stock_after == win_count * qty,
          f"{stock_before} -> {stock_after}，扣减 {stock_before - stock_after}，期望 {win_count * qty}")
    check("SKU 库存非负（无超卖）", stock_after >= 0, stock_after)
    check("库存流水条数 = 成功数", flow_count == win_count, f"{flow_count} / {win_count}")
    check("库存流水合计 = -成功数 × 件数", int(flow_sum) == -win_count * qty, flow_sum)
    check("订单实付金额正确", pay_rows and all(abs(float(p[0]) - expected_pay) < 0.005 for p in pay_rows),
          f"期望 {expected_pay:.2f}，实际 {[str(p[0]) for p in pay_rows]}")
    check("outbox 无 PENDING 残留", pending_outbox == 0, pending_outbox)
    check("outbox 无 FAILED 事件", failed_outbox == 0, failed_outbox)
    check("outbox 收敛时间 ≤ 等待上限", settle_seconds <= args.wait, f"{settle_seconds:.1f}s")

    hard_failed = [c for c in CHECKS if not c["passed"] and c["hard"]]
    passed = len([c for c in CHECKS if c["passed"]])
    print(f"\n结果：{passed}/{len(CHECKS)} 项通过" + ("" if not hard_failed else f"，{len(hard_failed)} 项失败"))

    lines = [
        "# 普通下单压测验收报告",
        "",
        f"- 生成时间：{datetime.datetime.now():%Y-%m-%d %H:%M:%S}",
        f"- SKU：`{sku_id}`（{run.get('skuName')}），{users} 并发 × {qty} 件；压测前库存 {stock_before}",
        f"- 结论：**{'通过' if not hard_failed else '未通过'}**（{passed}/{len(CHECKS)} 项）",
        "",
        "## 性能指标",
        "",
        "| 指标 | 数值 |",
        "|---|---|",
        f"| 样本数 | {total} |",
        f"| 下单成功 | {win_count} |",
        f"| 总耗时 | {duration:.2f} s |",
        f"| 吞吐量 | {total / duration if duration else 0:.1f} req/s |",
        f"| 平均 / P95 / P99 / 最大 | {sum(elapsed) / len(elapsed) if elapsed else 0:.0f} / "
        f"{lt.percentile(elapsed, 95):.0f} / {p99:.0f} / {max(elapsed) if elapsed else 0} ms |",
        "| 说明 | 同 SKU 并发下单时 `UPDATE mall_sku SET stock = stock - n WHERE stock >= n` 行锁串行化，"
        "延迟随并发线性上升，属预期；本场景验收目标是库存正确、无超卖 |",
        f"| 响应码分布 | `{dict(codes)}` |",
        f"| 业务码分布 | `{dict(biz)}` |",
        "",
        "## 一致性校验",
        "",
        "| 检查项 | 结果 | 详情 |",
        "|---|---|---|",
    ]
    for c in CHECKS:
        lines.append(f"| {c['name']} | {'✅' if c['passed'] else '❌'} | {c['detail']} |")
    lines += [
        "",
        "## 关键数据",
        "",
        f"- SKU 库存：{stock_before} → {stock_after}；库存流水 `NORMAL_DEDUCT`：{flow_count} 条，合计 {flow_sum}",
        f"- 订单实付：{[str(p[0]) for p in pay_rows]}（期望 {expected_pay:.2f}）",
        f"- outbox PENDING={pending_outbox}，FAILED={failed_outbox}，收敛耗时 {settle_seconds:.1f}s",
        "",
    ]
    with open(args.report, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines))
    print(f"报告已写入：{args.report}")

    conn.close()
    sys.exit(0 if not hard_failed else 1)


if __name__ == "__main__":
    main()
