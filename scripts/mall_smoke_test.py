"""商城 P1+P2 端到端冒烟脚本（需后端 + MySQL/Redis/RabbitMQ 已启动）。

覆盖：商品/分类查询与缓存、购物车、地址、优惠券领取与试算、普通下单（主/子单、库存扣减、幂等）、
      Mock 支付、支付后虚拟权益发放（MQ 异步）、管理员发货/确认收货、退款（库存回补）、取消订单。

用法：
  agent-python/.venv/Scripts/python.exe scripts/mall_smoke_test.py

可选环境变量：BASE_URL(默认 http://localhost:8080)、MYSQL_*（用于把测试账号提升为管理员）
"""
import datetime
import os
import sys
import time
import uuid
from decimal import Decimal

import httpx
import pymysql

BASE = os.environ.get("BASE_URL", "http://localhost:8080")
API = BASE + "/api/v1"
PASSWORD = "MallTest123"

passed = 0
failed = 0


def check(name, cond, extra=""):
    global passed, failed
    if cond:
        passed += 1
        print(f"  [PASS] {name}")
    else:
        failed += 1
        print(f"  [FAIL] {name} {extra}")


def raw(c, method, path, token=None, **kw):
    headers = kw.pop("headers", {})
    if token:
        headers["Authorization"] = f"Bearer {token}"
    r = c.request(method, API + path, headers=headers, **kw)
    try:
        body = r.json()
    except Exception:
        body = {"raw": r.text}
    return r.status_code, body


def ok(c, method, path, token=None, **kw):
    status, body = raw(c, method, path, token, **kw)
    if status != 200 or body.get("code") != 0:
        raise AssertionError(f"{method} {path} -> HTTP {status} {body}")
    return body.get("data")


def login_or_register(c, username):
    status, body = raw(c, "POST", "/auth/register",
                       json={"username": username, "password": PASSWORD, "nickname": username})
    if status != 200 or body.get("code") != 0:
        status, body = raw(c, "POST", "/auth/login", json={"username": username, "password": PASSWORD})
    assert status == 200 and body.get("code") == 0, body
    return body["data"]["token"], body["data"]["user"]


def promote_admin(username):
    conn = pymysql.connect(
        host=os.environ.get("MYSQL_HOST", "127.0.0.1"),
        port=int(os.environ.get("MYSQL_PORT", "3307")),
        user=os.environ.get("MYSQL_USER", "root"),
        password=os.environ.get("MYSQL_PASSWORD", "root123"),
        database=os.environ.get("MYSQL_DB", "fitness"),
        charset="utf8mb4",
        autocommit=True,
    )
    try:
        with conn.cursor() as cur:
            cur.execute("UPDATE `user` SET role = 'ADMIN' WHERE username = %s", (username,))
    finally:
        conn.close()


def d(v):
    return Decimal(str(v)).quantize(Decimal("0.01"))


def wait_until(fn, timeout=15, interval=0.5):
    deadline = time.time() + timeout
    last = None
    while time.time() < deadline:
        last = fn()
        if last:
            return last
        time.sleep(interval)
    return last


def main():
    with httpx.Client(timeout=20) as c:
        print("== 0. 账号准备 ==")
        # 每次冒烟用全新用户，保证「领券（每人限领 1 张）/ 首次下单」等断言可重复执行
        user_token, user = login_or_register(c, "mall_u" + uuid.uuid4().hex[:8])
        admin_token, admin = login_or_register(c, "mall_admin1")
        promote_admin("mall_admin1")
        check("管理员账号 role=ADMIN", ok(c, "GET", "/auth/me", admin_token).get("role") == "ADMIN")

        print("== 1. 商品查询与缓存 ==")
        cats = ok(c, "GET", "/mall/categories", user_token)
        check("分类列表（种子 4 个）", len(cats) >= 4, len(cats))
        page = ok(c, "GET", "/mall/products?page=1&size=50", user_token)
        check("商品分页（种子 8 个）", page["total"] >= 8, page["total"])
        detail = ok(c, "GET", "/mall/products/101", user_token)
        check("商品详情 101 含 3 个 SKU", len(detail["skus"]) == 3, len(detail["skus"]))
        status, _ = raw(c, "GET", "/mall/products/999999", user_token)
        check("不存在商品返回 404", status == 404, status)

        print("== 2. 管理端鉴权 ==")
        status, _ = raw(c, "GET", "/admin/mall/categories", user_token)
        check("普通用户访问管理端返回 403", status == 403, status)
        admin_cats = ok(c, "GET", "/admin/mall/categories", admin_token)
        check("管理员访问管理端成功", len(admin_cats) >= 4)

        print("== 3. 购物车 ==")
        ok(c, "POST", "/mall/cart/items", user_token, json={"skuId": 1001, "quantity": 2})
        cart = ok(c, "GET", "/mall/cart", user_token)
        item = next((x for x in cart if x["skuId"] == 1001), None)
        check("加购成功且数量正确", item is not None and item["quantity"] == 2, cart)
        if item:
            ok(c, "PUT", f"/mall/cart/items/{item['id']}", user_token, json={"quantity": 1, "checked": 1})
            ok(c, "DELETE", f"/mall/cart/items/{item['id']}", user_token)
            cart2 = ok(c, "GET", "/mall/cart", user_token)
            check("删除购物车条目", all(x["skuId"] != 1001 for x in cart2))

        print("== 4. 收货地址 ==")
        addr = ok(c, "POST", "/mall/addresses", user_token, json={
            "receiver": "测试用户", "phone": "13800138000", "province": "浙江省", "city": "杭州市",
            "district": "西湖区", "detail": "测试路 1 号", "isDefault": 1})
        check("创建地址成功", addr.get("id") is not None)
        addrs = ok(c, "GET", "/mall/addresses", user_token)
        check("地址列表包含新地址", any(a["id"] == addr["id"] for a in addrs))

        print("== 5. 优惠券 ==")
        status, body = raw(c, "POST", "/mall/coupons/1/claim", user_token)
        check("领取新人券（已领过则 409）", status == 200 or status == 409, (status, body))
        mine = ok(c, "GET", "/mall/coupons/mine?status=UNUSED", user_token)
        coupon = next((x for x in mine if x["templateId"] == 1), None)
        check("我的券中有未使用的新人券", coupon is not None)
        avail = ok(c, "GET", "/mall/coupons/available?goodsAmount=248", user_token)
        check("可用券试算包含新人券（减 5）", any(x["templateId"] == 1 and d(x["discount"]) == d(5) for x in avail))

        print("== 6. 结算试算（实物 + 虚拟混合）==")
        preview = ok(c, "POST", "/mall/orders/preview", user_token, json={
            "items": [{"skuId": 1001, "quantity": 1}, {"skuId": 1014, "quantity": 1}],
            "couponId": coupon["id"] if coupon else None})
        check("商品总额 248.00", d(preview["goodsAmount"]) == d("248.00"), preview["goodsAmount"])
        check("满 99 包邮（运费 0）", d(preview["freightAmount"]) == d("0.00"), preview["freightAmount"])
        check("优惠 5.00", d(preview["discountAmount"]) == d("5.00"), preview["discountAmount"])
        check("实付 243.00", d(preview["payAmount"]) == d("243.00"), preview["payAmount"])

        print("== 7. 普通下单 + 幂等 ==")
        req_id = "smoke-" + uuid.uuid4().hex[:16]
        order_req = {
            "items": [{"skuId": 1001, "quantity": 1}, {"skuId": 1014, "quantity": 1}],
            "addressId": addr["id"], "couponId": coupon["id"] if coupon else None,
            "remark": "smoke test", "requestId": req_id}
        order = ok(c, "POST", "/mall/orders", user_token, json=order_req)
        order_no = order["order"]["orderNo"]
        check("订单创建为 WAIT_PAY", order["order"]["status"] == "WAIT_PAY", order["order"]["status"])
        check("拆出实物 + 虚拟两个子单", sorted(s["subType"] for s in order["subOrders"]) == ["PHYSICAL", "VIRTUAL"],
              [s["subType"] for s in order["subOrders"]])
        status, _ = raw(c, "POST", "/mall/orders", user_token, json=order_req)
        check("同 requestId 重复提交返回 409", status == 409, status)

        print("== 8. Mock 支付 + 虚拟权益发放（MQ 异步）==")
        pay = ok(c, "POST", f"/mall/orders/{order_no}/pay", user_token, json={"channel": "MOCK"})
        check("发起支付返回 mock 标记与 payNo", pay.get("mock") is True and pay.get("payNo"))
        paid = ok(c, "POST", f"/mall/payments/{pay['payNo']}/mock-pay", user_token)
        check("Mock 支付成功", paid["status"] == "SUCCESS", paid)

        def virtual_fulfilled():
            o = ok(c, "GET", f"/mall/orders/{order_no}", user_token)
            v = next(s for s in o["subOrders"] if s["subType"] == "VIRTUAL")
            return v if v["status"] == "FULFILLED" else None

        vs = wait_until(virtual_fulfilled, timeout=20)
        check("虚拟子单异步发放为 FULFILLED", vs is not None)
        ents = ok(c, "GET", "/mall/entitlements/mine", user_token)
        check("权益表出现 PLAN 权益", any(e["entitlementType"] == "PLAN" and e["orderNo"] == order_no for e in ents))
        o_after_pay = ok(c, "GET", f"/mall/orders/{order_no}", user_token)
        phys = next(s for s in o_after_pay["subOrders"] if s["subType"] == "PHYSICAL")
        check("实物子单待发货 WAIT_SHIP", phys["status"] == "WAIT_SHIP", phys["status"])
        check("混合单主单状态仍为 PAID", o_after_pay["order"]["status"] == "PAID", o_after_pay["order"]["status"])

        print("== 9. 管理员发货 + 确认收货 -> 订单完成 ==")
        ok(c, "POST", f"/admin/mall/sub-orders/{phys['subOrderNo']}/ship", admin_token, json={"trackingNo": "SF10000001"})
        ok(c, "POST", f"/mall/sub-orders/{phys['subOrderNo']}/confirm-receive", user_token)
        o_done = ok(c, "GET", f"/mall/orders/{order_no}", user_token)
        check("全部子单履约后主单 COMPLETED", o_done["order"]["status"] == "COMPLETED", o_done["order"]["status"])

        print("== 10. 退款流程（未发货实物）==")
        stock_before = next(s["stock"] for s in ok(c, "GET", "/mall/products/102", user_token)["skus"] if s["id"] == 1004)
        refund_order = ok(c, "POST", "/mall/orders", user_token, json={
            "items": [{"skuId": 1004, "quantity": 1}], "addressId": addr["id"],
            "requestId": "smoke-" + uuid.uuid4().hex[:16]})
        r_no = refund_order["order"]["orderNo"]
        check("不足 99 收固定运费 8 元", d(refund_order["order"]["freightAmount"]) == d("8.00"),
              refund_order["order"]["freightAmount"])
        stock_after_order = next(s["stock"] for s in ok(c, "GET", "/mall/products/102", user_token)["skus"] if s["id"] == 1004)
        check("下单后 SKU 库存 -1", stock_after_order == stock_before - 1, (stock_before, stock_after_order))
        pay2 = ok(c, "POST", f"/mall/orders/{r_no}/pay", user_token, json={"channel": "MOCK"})
        ok(c, "POST", f"/mall/payments/{pay2['payNo']}/mock-pay", user_token)
        r_sub = ok(c, "GET", f"/mall/orders/{r_no}", user_token)["subOrders"][0]
        refund = ok(c, "POST", f"/mall/sub-orders/{r_sub['subOrderNo']}/refund", user_token, json={"reason": "不想要了"})
        check("退款申请 APPLIED", refund["status"] == "APPLIED", refund["status"])
        ok(c, "POST", f"/admin/mall/refunds/{refund['refundNo']}/approve", admin_token)
        o_refunded = ok(c, "GET", f"/mall/orders/{r_no}", user_token)
        check("退款后子单 REFUNDED", o_refunded["subOrders"][0]["status"] == "REFUNDED", o_refunded["subOrders"][0]["status"])
        check("全部退款后主单 REFUNDED", o_refunded["order"]["status"] == "REFUNDED", o_refunded["order"]["status"])
        stock_after_refund = next(s["stock"] for s in ok(c, "GET", "/mall/products/102", user_token)["skus"] if s["id"] == 1004)
        check("退款后 SKU 库存回补", stock_after_refund == stock_before, (stock_before, stock_after_refund))

        print("== 11. 取消订单 + 库存回补 ==")
        cancel_order = ok(c, "POST", "/mall/orders", user_token, json={
            "items": [{"skuId": 1004, "quantity": 1}], "addressId": addr["id"],
            "requestId": "smoke-" + uuid.uuid4().hex[:16]})
        c_no = cancel_order["order"]["orderNo"]
        ok(c, "POST", f"/mall/orders/{c_no}/cancel", user_token)
        o_cancelled = ok(c, "GET", f"/mall/orders/{c_no}", user_token)
        check("取消后主单 CANCELLED", o_cancelled["order"]["status"] == "CANCELLED", o_cancelled["order"]["status"])
        stock_after_cancel = next(s["stock"] for s in ok(c, "GET", "/mall/products/102", user_token)["skus"] if s["id"] == 1004)
        check("取消后 SKU 库存回补", stock_after_cancel == stock_before, (stock_before, stock_after_cancel))

        print("== 12. 管理端列表 ==")
        admin_orders = ok(c, "GET", f"/admin/mall/orders?keyword={order_no}", admin_token)
        check("管理端可按订单号查询", admin_orders["total"] >= 1 and admin_orders["list"][0]["orderNo"] == order_no)
        admin_refunds = ok(c, "GET", "/admin/mall/refunds?status=SUCCESS", admin_token)
        check("管理端退款列表包含已退单", any(x["refundNo"] == refund["refundNo"] for x in admin_refunds["list"]))

        print("== 13. 秒杀全链路（P3）==")
        now = datetime.datetime.now()
        start = (now - datetime.timedelta(minutes=1)).strftime("%Y-%m-%dT%H:%M:%S")
        end = (now + datetime.timedelta(hours=2)).strftime("%Y-%m-%dT%H:%M:%S")
        sess = ok(c, "POST", "/admin/mall/seckill/sessions", admin_token, json={
            "name": "smoke-seckill", "startTime": start, "endTime": end, "status": 1,
            "items": [{"skuId": 1004, "seckillPrice": 39.90, "stock": 5, "limitPerUser": 1,
                       "sortOrder": 1, "status": 1}]})
        sid = sess["session"]["id"]
        item_id = sess["items"][0]["id"]
        pre = ok(c, "POST", f"/admin/mall/seckill/items/{item_id}/preheat", admin_token)
        check("预热返回剩余库存 5 与动态路径", pre["remaining"] == 5 and bool(pre.get("pathToken")), pre)
        sessions = ok(c, "GET", "/mall/seckill/sessions", user_token)
        check("用户端秒杀列表包含新场次", any(x["session"]["id"] == sid for x in sessions))
        path = ok(c, "GET", f"/mall/seckill/sessions/{sid}/path", user_token)["pathToken"]
        cap = ok(c, "GET", "/mall/captcha", user_token)
        a, b = [int(x) for x in cap["question"].replace("= ?", "").split("+")]
        req_id = "sk-" + uuid.uuid4().hex[:16]
        r = ok(c, "POST", f"/mall/seckill/{sid}/{path}/items/{item_id}/order", user_token, json={
            "quantity": 1, "requestId": req_id, "addressId": addr["id"],
            "captchaId": cap["captchaId"], "captchaAnswer": str(a + b)})
        check("秒杀下单返回 QUEUED", r["status"] == "QUEUED", r)

        def seckill_created():
            res = ok(c, "GET", f"/mall/seckill/result/{req_id}", user_token)
            return res if res["status"] == "CREATED" else None

        created = wait_until(seckill_created, timeout=15)
        check("异步建单成功（消费者已处理）", created is not None and bool(created.get("orderNo")), created)
        sk_no = created["orderNo"] if created else ""
        if sk_no:
            sk_order = ok(c, "GET", f"/mall/orders/{sk_no}", user_token)
            check("秒杀订单类型 SECKILL、实付 39.90+8=47.90",
                  sk_order["order"]["orderType"] == "SECKILL" and d(sk_order["order"]["payAmount"]) == d("47.90"),
                  (sk_order["order"]["orderType"], sk_order["order"]["payAmount"]))
            cap2 = ok(c, "GET", "/mall/captcha", user_token)
            a2, b2 = [int(x) for x in cap2["question"].replace("= ?", "").split("+")]
            status, body = raw(c, "POST", f"/mall/seckill/{sid}/{path}/items/{item_id}/order", user_token, json={
                "quantity": 1, "requestId": "sk-" + uuid.uuid4().hex[:16],
                "captchaId": cap2["captchaId"], "captchaAnswer": str(a2 + b2)})
            check("同用户重复抢购被限购拦截（409）", status == 409, (status, body))
            pay3 = ok(c, "POST", f"/mall/orders/{sk_no}/pay", user_token, json={"channel": "MOCK"})
            ok(c, "POST", f"/mall/payments/{pay3['payNo']}/mock-pay", user_token)
            check("秒杀订单支付成功", ok(c, "GET", f"/mall/orders/{sk_no}", user_token)["order"]["status"] == "PAID")

    print(f"\n结果：{passed} passed, {failed} failed")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
