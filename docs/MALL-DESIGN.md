# 健身商城（Mall）设计文档

> 版本：v1.0 · 2026-12-24 · 基线 commit `3abc8a3`
> 配套：`V3__mall.sql`（表结构）、`V4__seed_mall.sql`（演示数据）、`ENGINEERING-STANDARDS.md`（工程规范）
> 状态：设计定稿，按第 16 节分阶段实施

---

## 1. 目标与需求基线

在现有 Fitness Agent（Spring Boot 3.3 + Vue 3 + FastAPI Agent）中新增内置商城，覆盖「实物 + 虚拟」商品、普通商城 + 秒杀频道、微信支付 V3（含 Mock 支付）、营销与售后，按生产级标准设计并压测。

| 维度 | 结论 |
|---|---|
| 商品 | 实物（补剂/装备/服饰）+ 虚拟（会员/课程/训练计划）混合 |
| 支付 | 微信支付 V3 Native 扫码（完整代码）+ Mock 支付提供者；暂无商户号，先 Mock 联调，拿到资料换配置 |
| 场景 | 普通商城 + 秒杀；秒杀多场次（如 10/14/20 点），活动库存独立、未售完不回补普通库存 |
| 限购 | 每人每商品限购 N 件（N 可配，N=1 即一人一单） |
| 库存 | **混合**：秒杀 Redis 预扣为准 + 异步落库 + 对账补偿；普通商品 DB 条件更新为准，Redis 只做缓存/预检 |
| 最终一致 | RabbitMQ 承载秒杀异步建单、超时关单、支付后履约、补偿；本地消息表（outbox）保证不丢消息 |
| 订单 | 主订单（支付维度）+ 子订单（履约维度：实物 / 虚拟） |
| 营销售后 | 优惠券（满减/无门槛/折扣）、运费（固定/满额包邮）、退款售后、虚拟权益发放 |
| 防刷 | 用户/IP 滑动窗口限流、动态秒杀路径、验证码/答题、黑名单风控（全部实现，压测可关） |
| 压测 | JMeter：1000 并发抢 100 件；0 超卖、0 重复下单、P99 < 500ms |
| 管理端 | 独立 `admin-vue` 项目（Vue 3 + Vite + Element Plus），`user.role = ADMIN` 鉴权 |
| 非目标 | AI 教练联动（按画像推荐商品、教练工具查订单）放到全流程完成后再做 |

---

## 2. 总体架构

```
                    ┌─────────────────────┐     ┌─────────────────────┐
                    │  frontend-vue 用户端  │     │  admin-vue 管理端    │
                    │  /mall /cart /orders │     │  /products /orders  │
                    └──────────┬──────────┘     └──────────┬──────────┘
                               │ /api/v1/mall/**           │ /api/v1/admin/mall/**
                               └─────────────┬─────────────┘
                                             ▼
                              ┌──────────────────────────────┐
                              │  Spring Boot 3.3 (backend)    │
                              │  com.fitness.mall             │
                              │  controller → service → mapper│
                              └───┬─────────┬─────────┬──────┘
                                  │         │         │
                       ┌──────────▼──┐ ┌────▼─────┐ ┌─▼──────────────┐
                       │ MySQL 8.4   │ │ Redis 7  │ │ RabbitMQ 3.13  │
                       │ 商城全部表   │ │ 缓存/库存 │ │ 建单/关单/履约  │
                       │ 权威数据     │ │ 限购/限流 │ │ outbox + DLX   │
                       └─────────────┘ └──────────┘ └────────────────┘
                                             │
                                   微信支付 V3 / Mock 支付
```

### 2.1 模块边界（后端 `com.fitness.mall`）

| 包 | 职责 | 不做什么 |
|---|---|---|
| `controller` | 协议转换、参数校验、`Result` 包装 | 业务规则、事务、拼 SQL |
| `service` | 业务编排、事务边界、归属校验、状态机 | 感知 `HttpServletRequest` |
| `mapper` | MyBatis-Plus 数据访问 | 业务判断 |
| `pay` | 支付渠道抽象（`PaymentProvider`）+ Mock + 微信 V3 | 订单状态机（由 service 驱动） |
| `mq` | 拓扑常量、消息信封、outbox 发布/消费、消费者 | 直接改业务表（调用 service） |
| `support` | Redis Lua 执行器、限流器、验证码、动态路径、ID 生成 | — |
| `config` | `MallProperties`、`RabbitMqConfig`、`MallRedisKeys`、admin 拦截器注册 | — |
| `enums` | 状态/类型枚举（DB 存枚举名） | — |

依赖方向：`controller → service → (mapper | pay | mq | support)`；`mq` 消费者只调用 `service`，不直接写表。

### 2.2 新增组件

| 组件 | 位置 | 说明 |
|---|---|---|
| RabbitMQ 3.13 | `docker-compose.yml` 新增 `rabbitmq` 服务（5672 / 15672 管理台） | 商城异步链路 |
| `admin-vue` | 仓库根目录新项目 + 独立 Dockerfile/nginx | 管理端，端口 8089 |
| 微信支付 SDK | `com.github.wechatpay-apiv3:wechatpay-java:0.2.17` | 仅在 `WECHAT_PAY_ENABLED=true` 时初始化 |

---

## 3. 数据模型（对应 `V3__mall.sql`）

### 3.1 表清单

| 域 | 表 | 说明 |
|---|---|---|
| 用户 | `user`（加 `role` 列） | `USER` / `ADMIN`，admin 接口按此鉴权 |
| 商品 | `mall_category`、`mall_product`、`mall_sku` | SPU + SKU，SKU 是库存/价格粒度；`product_type`=PHYSICAL/VIRTUAL |
| 秒杀 | `mall_seckill_session`、`mall_seckill_item`、`mall_seckill_record` | 场次 + 活动商品（独立 `stock`/`sold`/`limit_per_user`）+ 预扣记录（`uk(item_id,user_id)` 兜底一人一单） |
| 购物车 | `mall_cart_item` | `uk(user_id, sku_id)` |
| 地址 | `mall_address` | 实物订单快照进 `mall_order.address_snapshot` |
| 订单 | `mall_order`、`mall_sub_order`、`mall_order_item`、`mall_order_status_log` | 主单管支付，子单管履约 |
| 支付 | `mall_payment`、`mall_pay_notify_log` | 支付单 + 回调原文审计 |
| 售后 | `mall_refund` | 按子单退款 |
| 营销 | `mall_coupon_template`、`mall_coupon` | 模板 + 用户券 |
| 权益 | `mall_entitlement` | 虚拟商品发放记录，`uk(sub_order_no,product_id,sku_id)` 防重复发放 |
| 对账 | `mall_stock_flow` | 每次库存变动一条流水，`biz_type + biz_no` 可追溯 |
| 可靠 | `mall_outbox` | 本地消息表，与业务同事务写入 |

### 3.2 关键约束与设计点

- **一人一单兜底**：`mall_seckill_record.uk_seckill_item_user(item_id, user_id)` —— 即使 Redis 层被绕过，DB 也只允许一条；限购 N 件在一条记录里用 `quantity` 表达（一次下单最多 N 件）。
- **幂等**：`uk_seckill_request(request_id)`、`mall_payment.uk_payment_pay_no`、`mall_order.uk_order_no`、`mall_refund.uk_refund_no`。
- **普通库存**：`mall_sku.stock`，下单 `UPDATE ... SET stock = stock - #{qty} WHERE id = ? AND stock >= #{qty}`；取消/退款回补并写 `mall_stock_flow`。
- **秒杀库存**：`mall_seckill_item.stock` 为活动总库存、`sold` 为异步累计；秒杀期间以 Redis `mall:seckill:stock:{itemId}` 为准。
- **金额**：全部 `DECIMAL(10,2)`，服务端计算，前端只展示。
- **地址快照**：下单时把地址 JSON 写入 `mall_order.address_snapshot`，后续改地址不影响历史订单。
- **商品快照**：`mall_order_item` 冗余 `product_name/sku_name/price/product_type/virtual_type/image_url`。

---

## 4. 订单模型与状态机

### 4.1 主订单（`mall_order.status`）

```
                支付成功                全部子单履约完成
  WAIT_PAY ───────────────▶ PAID ───────────────────────▶ COMPLETED
     │                        │                              │
     │ 超时/主动取消            │ 全部子单退款成功               │ 全部子单退款成功
     ▼                        ▼                              ▼
 CANCELLED                REFUNDED ◀────────────────────── REFUNDED
```

- 主订单只管「支付」：`WAIT_PAY / PAID / COMPLETED / CANCELLED / REFUNDED`。
- 部分退款不改主单状态（仍为 PAID/COMPLETED），退款进度看子单与 `mall_refund`。

### 4.2 子订单（`mall_sub_order.status`）

| 类型 | 正常流转 | 售后 | 未支付取消 |
|---|---|---|---|
| 实物 PHYSICAL | `WAIT_SHIP → SHIPPED → COMPLETED` | `→ REFUNDING → REFUNDED`（未发货/未完成可退） | `→ CANCELLED` |
| 虚拟 VIRTUAL | `WAIT_FULFILL → FULFILLED` | `→ REFUNDING → REFUNDED`（仅未发放可退） | `→ CANCELLED` |

- 混合订单支付成功后：虚拟子单立即投递 `ORDER_PAID` 消息发放权益（`FULFILLED`）；实物子单 `WAIT_SHIP` 等管理端发货。
- 所有子单进入终态（`COMPLETED / FULFILLED / REFUNDED`）后主单 `COMPLETED`；若全部 `REFUNDED` 则主单 `REFUNDED`。

### 4.3 并发控制

- 所有状态迁移使用 **条件更新（CAS）**：`UPDATE ... SET status = #{to} WHERE id = ? AND status = #{from}`，影响行数为 0 视为已处理，直接幂等返回。
- 支付回调、关单、退款、发货可能并发：CAS + 子单状态校验保证只有一个赢家。
- 金额/库存类更新用 SQL 原子表达式（`stock = stock - ?`），不读后写。

---

## 5. 库存与防超卖

### 5.1 普通商品（DB 为准）

1. 下单事务内：按 `sku_id` 排序逐个执行 `UPDATE mall_sku SET stock = stock - qty WHERE id = ? AND stock >= qty`，任一失败抛 `409 库存不足` 回滚整个事务。
2. 写 `mall_stock_flow`（`NORMAL_DEDUCT`, `biz_no=order_no`, `change_qty=-qty`）。
3. 取消/超时关单/退款：`UPDATE mall_sku SET stock = stock + qty` + `NORMAL_RESTORE/REFUND_RESTORE` 流水（按 `biz_no` 查重防重复回补）。
4. 缓存：`mall:product:{id}`、`mall:sku:{id}` Cache Aside；更新商品/库存后删除对应 key；TTL 10 分钟 + 随机 0-120s 抖动；不存在的结果缓存空串 60s 防穿透。

### 5.2 秒杀（Redis 预扣为准，最终一致）

```
用户请求
  │
  ├─ 黑名单检查（userId / ip ∈ mall:blacklist:*）           → 403
  ├─ 滑动窗口限流（用户 5 次/10s，IP 50 次/10s）              → 429
  ├─ 验证码校验（captchaEnabled=true 时，一次性消费）         → 400
  ├─ 幂等：SET mall:idem:{userId}:{requestId} NX EX 300       → 409 重复提交
  ├─ Lua seckill_reserve（库存 + 限购 + 扣减，原子）           → 1 库存不足 / 2 超限购 / -1 未开始
  ├─ DB 事务：insert mall_seckill_record(RESERVED) + insert mall_outbox(SECKILL_ORDER_CREATE)
  │     └─ 失败（如唯一键冲突）→ Lua seckill_restore 回补
  ├─ 立即尝试投递 outbox（失败由定时任务补发）→ 返回 {requestId, status: QUEUED}
  │
  ▼
RabbitMQ mall.order.create.queue（消费端手动 ACK）
  └─ 事务：校验 record=RESERVED → 建主单/子单/明细/支付单 → sold+1 → stock_flow(SECKILL_DEDUCT)
           → record=CREATED + order_no → 写延迟关单 outbox（5 分钟）→ Redis result=orderNo
  └─ 幂等：record 已 CREATED 直接跳过；record CANCELLED 则不建单并回补
  │
  ▼
客户端轮询 GET /api/v1/mall/seckill/result/{requestId} → PENDING / CREATED(orderNo) / FAILED
```

**回补**：超时关单 / 主动取消 / 退款 → `seckill_restore.lua`（库存 +qty、用户已购 -qty）+ `mall_seckill_item.sold - qty` + `SECKILL_RESTORE` 流水 + `record=CANCELLED`。所有回补先 CAS 状态，保证只执行一次。

**一致性对账**（`MallReconcileJob`，每 60 秒）：
1. 补偿：`RESERVED` 且创建超过 2 分钟仍无 `order_no` 的记录 → 视为建单消息丢失，执行回补并标记 `CANCELLED`，result 写 `FAILED`。
2. 库存对账：对进行中场次校验 `redis_stock + sold + ΣRESERVED.quantity == item.stock`，不一致记录 ERROR 日志（后续可接告警）。
3. 超时兜底：`WAIT_PAY` 且 `expire_time < now` 的订单直接走关单逻辑（幂等，防延迟消息丢失）。
4. Outbox 补发：`PENDING` 且到 `next_retry_at` 的消息重新投递，指数退避，10 次失败置 `FAILED`。

### 5.3 为什么是混合方案

- 普通商品并发低、SKU 多，DB 条件更新零额外组件、强一致、对账简单。
- 秒杀是「读多写少 + 瞬时高并发」，Redis Lua 单线程原子扣减把流量挡在 DB 之前；订单落库异步化，最终一致由 outbox + 重试 + 对账补偿保证。
- 两套库存互不干扰：秒杀活动库存独立，不扣 `mall_sku.stock`（未售完不回补普通库存）。

---

## 6. Redis Key 规范与 Lua

### 6.1 Key 一览（前缀统一 `mall:`）

| Key | 类型 | TTL | 用途 |
|---|---|---|---|
| `mall:product:{productId}` | String(JSON) | 10min + 随机 | 商品详情缓存 |
| `mall:sku:{skuId}` | String(JSON) | 10min + 随机 | SKU 缓存 |
| `mall:seckill:stock:{itemId}` | String(int) | 场次结束 + 1h | 秒杀剩余库存（权威） |
| `mall:seckill:user:{itemId}` | Hash(userId→qty) | 场次结束 + 1h | 用户已购件数（限购） |
| `mall:seckill:path:{sessionId}` | String | 场次结束 + 1h | 动态秒杀路径 token |
| `mall:seckill:result:{requestId}` | String | 10min | 异步建单结果轮询 |
| `mall:idem:{userId}:{requestId}` | String | 5min | 下单幂等 token |
| `mall:ratelimit:{scope}:{id}` | ZSET | window | 滑动窗口限流 |
| `mall:captcha:{captchaId}` | String | 2min | 验证码答案（一次性） |
| `mall:blacklist:user` / `mall:blacklist:ip` | Set | 永久（管理端维护） | 风控黑名单 |

### 6.2 Lua 脚本（`resources/scripts/mall/`）

| 脚本 | KEYS | ARGV | 返回 |
|---|---|---|---|
| `seckill_reserve.lua` | stock, user | userId, quantity, limitPerUser | `0` 成功 / `-1` 未预热 / `1` 库存不足 / `2` 超限购 |
| `seckill_restore.lua` | stock, user | userId, quantity | `1` 已回补 / `0` 库存 key 不存在 |
| `seckill_preheat.lua` | stock, user | stock, ttlSeconds | `1` |
| `rate_limit_sliding.lua` | zset key | nowMs, windowMs, limit, member | `1` 放行 / `0` 限流 |

> 关键点：库存校验、限购校验、扣库存、累计已购必须在**同一个 Lua** 内完成，否则并发下会出现「超卖」或「限购被击穿」。回补同理。

### 6.3 动态路径与验证码

- `GET /api/v1/mall/seckill/sessions/{sessionId}/path`（需登录）返回 `mall:seckill:path:{sessionId}` 的值（随机 16 位，场次创建/预热时生成）；下单 URL 必须带该 token，压测前由准备脚本统一获取，客户端无法提前固定接口路径。
- 验证码为算术题：`GET /api/v1/mall/captcha` 返回 `{captchaId, question}`（如 `7 + 5 = ?`），答案存 `mall:captcha:{captchaId}` TTL 120s，校验后立即删除（一次性）。`fitness.mall.seckill.captcha-enabled=false` 时跳过（压测/演示）。

---

## 7. RabbitMQ 设计与最终一致

### 7.1 拓扑（`RabbitMqConfig`）

| Exchange | 类型 | Queue | Routing Key | 参数 |
|---|---|---|---|---|
| `mall.exchange` | topic | `mall.order.create.queue` | `mall.order.create` | DLX → `mall.dlx.exchange` |
| `mall.exchange` | topic | `mall.order.delay.5m.queue` | `mall.order.close.delay.5m` | `x-message-ttl=300000`，DLX → `mall.exchange` / `mall.order.close` |
| `mall.exchange` | topic | `mall.order.delay.30m.queue` | `mall.order.close.delay.30m` | `x-message-ttl=1800000`，DLX 同上 |
| `mall.exchange` | topic | `mall.order.close.queue` | `mall.order.close` | DLX → `mall.dlx.exchange` |
| `mall.exchange` | topic | `mall.order.paid.queue` | `mall.order.paid` | DLX → `mall.dlx.exchange` |
| `mall.dlx.exchange` | direct | `mall.dlx.queue` | `mall.dead` | 失败/重试耗尽消息 |

### 7.2 消息信封

```json
{ "eventId": "32位hex", "type": "SECKILL_ORDER_CREATE | ORDER_CLOSE | ORDER_PAID", "payload": { ... }, "occurredAt": 1798000000000 }
```

### 7.3 可靠性组合

| 环节 | 措施 |
|---|---|
| 不丢消息 | **本地消息表 outbox**：业务 DB 事务内写 `mall_outbox`，定时任务（1s）投递并删除/置 `SENT`；投递前/后都可用对账补偿 |
| 投递确认 | `publisher-confirm-type: correlated` + `publisher-returns: true`；未 ack 保持 `PENDING` 重试 |
| 消费可靠 | 手动 ACK（`acknowledge-mode: manual`）；处理成功 `basicAck`，业务异常重试 3 次后 `basicNack(requeue=false)` 进死信；`default-requeue-rejected: false` 防死循环 |
| 消费幂等 | 状态 CAS + 唯一键 + 事件类型判断；`eventId` 仅用于日志追踪 |
| 超时关单 | 延迟队列（5m/30m）+ 每分钟兜底扫描 `status=WAIT_PAY AND expire_time<now` |
| 死信处理 | `mall.dlx.queue` 监听：记录 ERROR 日志 + 后续可人工重放；秒杀建单死信由对账任务自动回补 |

### 7.4 事件与消费者

| 事件 | 生产者 | 消费者 | 动作 |
|---|---|---|---|
| `SECKILL_ORDER_CREATE` | 秒杀下单（outbox） | `SeckillOrderConsumer` | 建单（见 5.2） |
| `ORDER_CLOSE` | 建单/支付单创建时写延迟 outbox | `OrderCloseConsumer` | 未支付则关单 + 回补库存/券 + 关支付单 |
| `ORDER_PAID` | 支付成功处理（outbox） | `OrderPaidConsumer` | 虚拟子单发放权益（幂等）；实物子单等待发货 |

---

## 8. 支付设计

### 8.1 抽象

```java
public interface PaymentProvider {
    PaymentChannel channel();
    PrepayResult prepay(MallPayment payment, MallOrder order);   // 返回 codeUrl / mock 标记
    boolean verifyNotify(...);                                    // 回调验签 + 解密
    RefundResult refund(MallRefund refund, MallPayment payment);  // 退款
    QueryResult query(String payNo);                              // 主动查单
}
```

- `MockPayProvider`：`prepay` 直接返回 `mock=true`；前端调用 `POST /api/v1/mall/payments/{payNo}/mock-pay` 模拟支付成功（仅 `fitness.mall.pay.mock-enabled=true` 时可用）。
- `WechatPayV3Provider`：基于 `wechatpay-java 0.2.17`，Native 扫码。
  - 下单：`NativePayService.prepay` → `code_url` 存 `mall_payment.code_url`。
  - 回调：`POST /api/v1/mall/pay/wechat/notify`（`permitAll`）→ `NotificationParser.parse` 验签解密 → `mall_pay_notify_log` 落原文 → 校验 `out_trade_no=payNo` 与金额（分）→ `PaymentService.handleSuccess`（幂等）→ 返回 `{"code":"SUCCESS"}`。
  - 查单兜底：`POST /api/v1/mall/payments/{payNo}/sync` 或定时任务调 `query`，处理「回调丢失」。
  - 退款：`RefundService.create` → `channel_refund_id`；回调/查询成功 → 更新 `mall_refund` 与子单。
  - 配置：`WECHAT_PAY_ENABLED / APP_ID / MCH_ID / API_V3_KEY / MERCHANT_SERIAL_NO / PRIVATE_KEY_PATH / NOTIFY_URL`；`enabled=false` 时不初始化 SDK（无网络依赖）。
  - 本地联调：默认 `mock-enabled=true`，真实 V3 代码路径与 Mock 共用同一 `PaymentService.handleSuccess`，切换只改配置。

### 8.2 支付成功处理（幂等）

```
PaymentService.handleSuccess(payNo, transactionId):
  payment = CAS(WAIT_PAY -> SUCCESS) 影响行数 0 → 已处理，直接返回
  order   = CAS(WAIT_PAY -> PAID)    影响行数 0 → 订单已关/已支付，记录日志
  sub_orders: 虚拟 -> WAIT_FULFILL（待 MQ 发放）；实物 -> WAIT_SHIP
  写 outbox ORDER_PAID（虚拟权益发放）
  写状态日志
```

金额校验：回调金额（分）必须等于 `mall_payment.amount`；不一致记 ERROR 并拒绝。

---

## 9. 营销与售后

### 9.1 优惠券

| 项 | 规则 |
|---|---|
| 类型 | `FULL_REDUCTION` 满减、`NO_THRESHOLD` 无门槛、`DISCOUNT` 折扣（可封顶） |
| 领取 | `POST /api/v1/mall/coupons/{templateId}/claim`：校验模板启用/在有效期内/总库存（`UPDATE ... claimed = claimed + 1 WHERE id=? AND (total=0 OR claimed < total)`）/每人限领（查 `mall_coupon` 数量）→ 插入用户券，`expire_time = now + valid_days` |
| 试算 | `goodsAmount >= threshold`；折扣券 `discount = min(goodsAmount * (1 - rate), max_discount)`，四舍五入到分；减免不超过商品金额 |
| 使用 | 单笔订单用 1 张，不叠加；下单时 CAS `UNUSED → USED` 并写 `order_no`；仅抵扣商品金额，不含运费 |
| 回滚 | 订单取消/超时/退款成功 → 若 `expire_time > now` 回 `UNUSED` 并清 `order_no`，否则置 `EXPIRED` |
| 过期 | 查询时惰性判断 `expire_time < now` 视为过期；定时任务每日批量置 `EXPIRED`（可选） |

### 9.2 运费

- 仅实物商品计运费：`physicalAmount > 0 && physicalAmount < freeThreshold` → `fixed`（默认 8 元）；`>= 99` 包邮；纯虚拟订单运费 0。
- 配置：`fitness.mall.freight.fixed / free-threshold`。

### 9.3 退款（按子单）

```
用户申请（未发货实物 / 未发放虚拟）→ APPLIED（子单状态不变，驳回无需恢复）
  → 管理端审核通过 → APPROVED，子单 CAS 到 REFUNDING → 调渠道退款（Mock 直接成功 / V3 退款）
  → 成功 → SUCCESS：子单 REFUNDED；回补库存（实物）或撤销权益（虚拟未使用）；整单全部退款（主单 REFUNDED）时释放优惠券
  → 驳回 → REJECTED（可重新申请）
```

- 子单状态先 CAS 到 `REFUNDING`（防并发重复申请/重复退款）。
- 退款金额 = 子单金额（按子单实付分摊，运费不退；若整单仅此一个子单且未发货，可退运费——第一版按子单金额退，运费规则写入文档）。
- 全部子单 `REFUNDED` → 主单 `REFUNDED`。
- `mall_refund.refund_no` 唯一，作为渠道 `out_refund_no`。

### 9.4 虚拟权益

- 支付成功消费 `ORDER_PAID`：对每个虚拟子单，按 `mall_entitlement.uk(sub_order_no, product_id, sku_id)` 幂等插入。
  - `MEMBERSHIP`：取该用户 `ACTIVE` 且未过期的会员权益 `expire_at` 最大值（无则 `now`），`newExpire = max(now, oldExpire) + membership_days`；插入新权益记录（或更新用户会员到期时间），旧记录保持可追溯。
  - `COURSE / PLAN`：`expire_at = NULL`，买断有效；重复购买幂等（唯一键）。
- 权益查询：`GET /api/v1/mall/entitlements/mine`（会员到期时间 + 课程/计划列表）。
- 撤销：虚拟子单退款（仅未使用可退；第一版虚拟 `FULFILLED` 后不可退，管理员可手工 `REVOKED`）。

---

## 10. 秒杀防刷与风控

| 手段 | 实现 |
|---|---|
| 接口限流 | `rate_limit_sliding.lua`：用户维度 `mall:ratelimit:user:{userId}`（默认 5 次/10s）、IP 维度 `mall:ratelimit:ip:{ip}`（50 次/10s），超限 429 |
| 动态路径 | 下单 URL 含 `mall:seckill:path:{sessionId}` 随机 token；活动开始前 5 分钟才生成/可见（`GET .../path`） |
| 验证码/答题 | 算术题 `GET /api/v1/mall/captcha`，下单带 `captchaId + captchaAnswer`；`captcha-enabled` 开关，压测时关闭 |
| 黑名单 | `mall:blacklist:user` / `mall:blacklist:ip` Set，管理端增删；下单前校验，命中返回 403 |
| 幂等防重 | `mall:idem:{userId}:{requestId}` `SET NX EX 300`；同 requestId 重试返回同一结果 |

---

## 11. 接口清单

统一约定：响应 `Result<T>`（`code=0` 成功）；分页返回 `PageVO<T>`；鉴权 `Authorization: Bearer <JWT>`（沿用现有 `JwtUtil` / `UserContext`）；业务错误 `BusinessException(code, message)`。

### 11.1 用户端 `/api/v1/mall/**`

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/categories` | 分类列表 |
| GET | `/products?categoryId=&keyword=&page=&size=` | 商品分页（上架） |
| GET | `/products/{id}` | 商品详情 + SKU 列表（带缓存） |
| GET | `/cart` | 购物车（SKU/库存/价格实时） |
| POST | `/cart/items` `{skuId, quantity}` | 加购（已存在则累加） |
| PUT | `/cart/items/{id}` `{quantity, checked}` | 改数量/勾选 |
| DELETE | `/cart/items/{id}` / `DELETE /cart` | 删除 / 清空 |
| GET/POST/PUT/DELETE | `/addresses[/{id}]` | 收货地址 CRUD；`POST /addresses/{id}/default` 设默认 |
| GET | `/coupons/mine?status=` | 我的券 |
| GET | `/coupons/available?goodsAmount=` | 当前可用券及抵扣试算 |
| POST | `/coupons/{templateId}/claim` | 领券 |
| POST | `/orders/preview` `{items:[{skuId,quantity}], couponId?}` | 结算试算（商品/优惠/运费/实付） |
| POST | `/orders` `{items, addressId?, couponId?, remark?, requestId}` | 普通下单（实物需地址；虚拟可无） |
| GET | `/orders?status=&page=&size=` | 我的订单 |
| GET | `/orders/{orderNo}` | 订单详情（主单 + 子单 + 明细 + 支付/退款/物流） |
| POST | `/orders/{orderNo}/cancel` | 取消未支付订单 |
| POST | `/orders/{orderNo}/pay` `{channel}` | 发起支付：创建支付单，返回 `{payNo, channel, codeUrl?, mock}` |
| POST | `/payments/{payNo}/mock-pay` | Mock 支付成功（仅 mock 开启） |
| POST | `/payments/{payNo}/sync` | 主动查单同步状态 |
| POST | `/sub-orders/{subOrderNo}/confirm-receive` | 确认收货 |
| POST | `/sub-orders/{subOrderNo}/refund` `{reason}` | 申请退款 |
| GET | `/entitlements/mine` | 我的虚拟权益（会员到期时间 / 课程 / 计划） |
| GET | `/seckill/sessions` | 秒杀场次列表（含商品、状态） |
| GET | `/seckill/sessions/{sessionId}` | 场次详情 |
| GET | `/seckill/sessions/{sessionId}/path` | 获取动态路径 token |
| GET | `/captcha` | 获取验证码题目 |
| POST | `/seckill/{sessionId}/{pathToken}/items/{itemId}/order` `{quantity, requestId, captchaId?, captchaAnswer?}` | 秒杀下单 → `{requestId, status:"QUEUED"}` |
| GET | `/seckill/result/{requestId}` | 轮询建单结果 `{status, orderNo, message}` |

### 11.2 支付回调

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/v1/mall/pay/wechat/notify` | 微信 V3 回调（`permitAll`，验签 + 解密 + 幂等） |

### 11.3 管理端 `/api/v1/admin/mall/**`（`role=ADMIN`）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET/POST/PUT/DELETE | `/categories[/{id}]` | 分类管理 |
| GET/POST/PUT/DELETE | `/products[/{id}]` | 商品管理（含 SKU 列表，上下架） |
| GET/POST/PUT/DELETE | `/seckill/sessions[/{id}]` | 秒杀场次管理（含活动商品） |
| POST | `/seckill/items/{itemId}/preheat` | 预热活动库存到 Redis（重置 stock/user/result 并生成 path） |
| GET/POST/PUT | `/coupon-templates[/{id}]` | 优惠券模板 |
| GET | `/orders?status=&keyword=&page=&size=` | 订单列表 |
| GET | `/orders/{orderNo}` | 订单详情 |
| POST | `/sub-orders/{subOrderNo}/ship` `{trackingNo}` | 实物发货 |
| GET | `/refunds?status=&page=&size=` | 退款列表 |
| POST | `/refunds/{refundNo}/approve` / `/reject` `{reason}` | 退款审核 |
| GET/POST/DELETE | `/risk/blacklist` | 黑名单管理 `{type: USER|IP, value}` |

---

## 12. 管理端 `admin-vue`

- 技术栈：Vue 3 + Vite + Vue Router + Element Plus + axios（独立 `package.json`、`Dockerfile`、`nginx.conf`，端口 8089）。
- 登录：复用 `POST /api/v1/auth/login`，登录后调 `GET /api/v1/auth/me` 校验 `role=ADMIN`（`UserVO` 增加 `role` 字段），token 存 localStorage；路由守卫校验。
- 页面：登录、布局（侧边菜单）、分类、商品（含 SKU 编辑/上下架）、秒杀（场次 + 活动商品 + 预热按钮）、优惠券模板、订单（列表/详情/发货）、退款审核、风控黑名单。
- 接口统一 `/api/v1/admin/mall/**`，由后端 `AdminRoleInterceptor` 校验 DB `user.role`（不信任前端）。

---

## 13. 用户端页面（现有 `frontend-vue`）

在 `Layout.vue` 导航增加「商城」「购物车」「我的订单」入口；新增路由：

| 路由 | 页面 | 要点 |
|---|---|---|
| `/mall` | 商城首页 | 分类 chips、秒杀横幅、商品卡片网格 |
| `/mall/product/:id` | 商品详情 | 图、SKU 选择、加购 / 立即购买 |
| `/seckill` | 秒杀频道 | 场次倒计时、活动商品、抢购按钮、排队结果轮询 |
| `/cart` | 购物车 | 勾选、数量、结算 |
| `/checkout` | 结算页 | 地址选择、优惠券选择、金额明细、提交订单 |
| `/orders` | 我的订单 | 状态筛选、支付/取消/确认收货/申请退款 |
| `/orders/:orderNo` | 订单详情 | 主子单状态、物流、支付、退款、权益提示 |
| `/entitlements` | 我的权益 | 会员到期时间、课程/计划 |

接口统一走 `src/api/mall.js`（复用 `http.js`）；金额展示用 `¥`；商品图用 `public/mall/*.svg` 占位。

---

## 14. JMeter 压测方案

### 14.1 目标

- 秒杀：**1000 并发抢 100 件库存**，验收：0 超卖（订单数 ≤ 100 且 = 100）、0 重复下单（同一用户仅 1 单）、P99 < 500ms、无 5xx。
- 普通下单：200 并发，库存正确、无超卖。

### 14.2 脚本与数据（`scripts/loadtest/`）

| 文件 | 作用 |
|---|---|
| `run_loadtest.py` | 一键执行：准备数据 → 同 Docker 网络运行 JMeter 容器 → 验收，产出 JTL / HTML 报告 / 验收报告 |
| `prepare_seckill_test.py` | 注册/登录 1000 个压测用户（`loadtest_u0001..`），创建管理员与独立秒杀场次（默认库存 100、限购 1）并预热，生成 `data/seckill-users.csv`（`userId,token,sessionId,itemId,pathToken,requestId`）与 `data/seckill-run.json` |
| `prepare_normal_test.py` | 注册/登录 200 个压测用户并为每人准备收货地址，记录 SKU 初始库存，生成 `data/normal-users.csv` 与 `data/normal-run.json` |
| `mall-seckill.jmx` | 线程组 1000 线程 / ramp-up 1s / 循环 1；CSV Data Set；HTTP Header Manager（JSON + Bearer）；Synchronizing Timer（集合点）；POST 秒杀下单；JSR223 断言（提取业务码/订单状态，400/409/429 视为预期业务结果，5xx 判失败）；Summary Report |
| `mall-normal-order.jmx` | 普通下单 200 并发（独立用户 + SKU 1004） |
| `verify_seckill.py` | 解析 JTL（成功率、响应码/业务码分布、P50/P95/P99、吞吐）+ MySQL/Redis 断言：订单数=100、去重用户=100、无用户重复、`sold=100`、Redis 库存=0、Redis 已购用户=100、`Σmall_stock_flow(SECKILL_DEDUCT)=-100`、无 `RESERVED`/`CANCELLED`、outbox 无残留、每个成功请求的异步结果 key 指向已生成订单 |
| `verify_normal.py` | 解析 JTL + 断言：订单数=成功数、订单号可追溯、库存扣减=成功数×件数、流水合计一致、实付金额正确、无超卖、outbox 收敛 |
| `lt_common.py` | 公共工具（HTTP、注册/登录、MySQL、内置极简 Redis RESP 客户端、分位数） |

### 14.3 执行步骤

```bash
# 1. 启动依赖（MySQL/Redis/RabbitMQ/backend）
docker compose up -d mysql redis rabbitmq backend

# 2. 压测参数：放宽限流（1000 并发同 IP）并调大线程/连接池；生产默认值不变
MALL_SECKILL_USER_PER_10S=1000 MALL_SECKILL_IP_PER_10S=100000 \
DB_POOL_MAX=100 SERVER_TOMCAT_THREADS_MAX=1000 docker compose up -d backend

# 3. 一键压测 + 验收（默认在 fitness-agent_default 网络内起临时 JMeter 容器，避免 Docker Desktop 端口转发失真）
agent-python/.venv/Scripts/python.exe scripts/loadtest/run_loadtest.py seckill
agent-python/.venv/Scripts/python.exe scripts/loadtest/run_loadtest.py normal
```

压测时配置：`captcha-enabled=false`、限流阈值抬高或 `MALL_SECKILL_RATE_LIMIT_ENABLED=false`（通过环境变量覆盖），生产默认值保持 5/10s。
详细步骤、手动分步命令、常见问题见 [LOADTEST.md](LOADTEST.md)。

### 14.4 验收指标（2026-12-24 实测结果）

| 指标 | 目标 | 实测 |
|---|---|---|
| 超卖 | 0（订单数 = 100，Redis 库存 = 0，sold = 100） | ✅ 订单 100、Redis 0、sold 100、流水 -100 |
| 重复下单 | 0（同一 user 最多 1 条 record / 1 单） | ✅ 0 |
| 成功率 | 恰好 100 个成功（QUEUED → CREATED），其余明确失败（库存不足/限流） | ✅ 100 成功 / 900 个 409 |
| P99 响应时间 | < 500ms | ✅ 379ms（同网络容器执行；宿主机经 Docker Desktop 端口转发为 1871ms，见报告） |
| 5xx | 0 | ✅ 0 |
| 最终一致 | 压测结束后 30s 内 `RESERVED` 清零、outbox `PENDING` 清零、Redis/DB 对账一致 | ✅ 0s 收敛 |
| 普通下单 200 并发 | 库存正确、无超卖 | ✅ 200/200，库存 600→400，流水 -200 |

完整报告见 [LOADTEST-REPORT.md](LOADTEST-REPORT.md)。

---

## 15. 安全与权限

- 管理端接口 `/api/v1/admin/mall/**` 由 `AdminRoleInterceptor` 查库校验 `user.role=ADMIN`，否则 403；普通用户接口一律 `UserContext.userId()` 归属校验（订单/地址/券/子单按 userId 过滤）。
- 金额、库存、优惠全部服务端计算；请求体只传 `skuId/quantity/couponId/addressId`。
- 支付回调验签（V3）+ 金额比对 + 幂等 CAS；回调原文入 `mall_pay_notify_log`。
- 秒杀接口：限流、动态路径、验证码、黑名单、幂等 token；错误信息不暴露内部细节。
- 参数校验：Bean Validation（`@Valid` + `@Min/@Max/@Size`），分页上限 100。
- 敏感配置走环境变量（`WECHAT_PAY_*`），不入库、不进日志。

---

## 16. 测试策略

| 层 | 内容 |
|---|---|
| 单测 | 运费/优惠计算、状态机 CAS 方法、Lua 脚本返回码（mock Redis 或 embedded）、秒杀服务幂等分支、支付回调幂等 |
| 集成 | MockMvc 下单/取消/支付/退款流程；`@SpringBootTest` 可选（依赖真实 MySQL/Redis/RabbitMQ，CI 不跑，本地脚本跑） |
| 压测 | JMeter 1000 并发秒杀 + 200 并发普通下单 + `verify_seckill.py` |
| 回归 | 现有 5 个 Java 单测 + 24 个 Python 用例 + 前端 lint/build 保持通过 |

---

## 17. 分阶段迭代排期

| 阶段 | 内容 | 状态 |
|---|---|---|
| P0 基础 | 设计文档、`V3/V4` 迁移、compose RabbitMQ、application.yml、pom 依赖、枚举、`MallProperties`、Redis key、Lua 脚本、MQ 拓扑 | ✅ 本次完成 |
| P1 商品与购物 | 实体/Mapper、商品/分类/SKU 查询（缓存）、购物车、地址、优惠券领取/查询、admin 商品/分类/券 CRUD、`AdminRoleInterceptor`、`UserVO.role` | ✅ 已完成 |
| P2 订单与支付 | 结算试算、普通下单（DB 扣库存 + outbox 延迟关单）、取消、支付单、Mock 支付、支付回调、超时关单消费者、兜底扫描、退款、虚拟权益 | ✅ 已完成 |
| P3 秒杀 | 场次/活动管理、预热、动态路径、验证码、限流、黑名单、Lua 预扣、异步建单消费者、对账任务、轮询结果 | ✅ 已完成 |
| P4 前端 | 用户端 `/mall` 等页面 + 导航；`admin-vue` 独立项目 + Dockerfile/nginx + compose 服务 | ✅ 已完成 |
| P5 压测验收 | JMeter 脚本、数据准备脚本、验收脚本、压测报告；真实微信 V3 配置切换文档 | ✅ 已完成（[LOADTEST.md](LOADTEST.md)、[LOADTEST-REPORT.md](LOADTEST-REPORT.md)、[WECHAT-PAY-V3.md](WECHAT-PAY-V3.md)） |

---

## 18. 附录

### 18.1 配置项（`application.yml -> fitness.mall`）

```yaml
fitness:
  mall:
    freight: { fixed: 8.00, free-threshold: 99.00 }
    order: { normal-expire-minutes: 30, seckill-expire-minutes: 5 }
    seckill:
      captcha-enabled: ${MALL_SECKILL_CAPTCHA_ENABLED:false}
      rate-limit:
        enabled: ${MALL_SECKILL_RATE_LIMIT_ENABLED:true}
        user-per-10s: ${MALL_SECKILL_USER_PER_10S:5}
        ip-per-10s: ${MALL_SECKILL_IP_PER_10S:50}
    pay:
      mock-enabled: ${MALL_PAY_MOCK_ENABLED:true}
    # 另：server.tomcat.threads.max / spring.datasource.hikari.maximum-pool-size 支持 SERVER_TOMCAT_THREADS_MAX / DB_POOL_MAX 覆盖
      wechat:
        enabled: ${WECHAT_PAY_ENABLED:false}
        app-id / mch-id / api-v3-key / merchant-serial-no / private-key-path / notify-url
```

### 18.2 管理员初始化

```sql
-- 将已有用户提升为管理员（admin-vue 登录用）
UPDATE `user` SET role = 'ADMIN' WHERE username = '你的用户名';
```

### 18.3 关键错误码约定

| code | 场景 |
|---|---|
| 400 | 参数/业务校验失败（下架、超出限购、验证码错误、无可用地址等） |
| 401 | 未登录 / token 失效 |
| 403 | 无权限（非 ADMIN 访问管理端、黑名单、访问他人订单） |
| 404 | 商品/订单/支付单/退款单不存在 |
| 409 | 库存不足、重复提交（幂等 token 冲突）、状态不允许（已支付/已取消） |
| 429 | 限流（登录限流 / 秒杀限流） |
| 500 | 系统异常（统一 `GlobalExceptionHandler` 记日志） |

### 18.4 压测发现并修复的问题（P5）

- **容器时区**：backend 容器 JVM 默认 UTC，`LocalDateTime.now()` 与 MySQL（`TZ=Asia/Shanghai`）差 8 小时，导致秒杀全部「尚未开始」、订单超时时间错位 → `docker-compose.yml` 为 backend/agent 增加 `TZ: Asia/Shanghai`。
- **地址并发死锁**：`AddressService.clearDefault` 无条件 `UPDATE ... WHERE user_id=? AND is_default=1` 在无匹配行时对 `idx_address_user` 加间隙锁，多用户并发新增地址互相死锁 → 先 `selectCount` 确认存在默认地址再 UPDATE；补 `AddressServiceTest`。
- **配置可调**：`fitness.mall.seckill.rate-limit.enabled`、`user-per-10s`、`ip-per-10s`、`captcha-enabled` 均支持环境变量覆盖；`server.tomcat.threads.*`、`spring.datasource.hikari.maximum-pool-size` 支持环境变量覆盖（压测/生产调优）。
- **压测客户端位置**：Docker Desktop（Windows）`localhost` 端口转发在 1000 并发下叠加约 700ms 延迟，压测客户端放在同一 Docker 网络内执行（`run_loadtest.py` 默认）。

### 18.5 P1/P2 本地验证

```bash
# 1. 启动依赖与后端（首次会执行 V3/V4 迁移）
docker compose up -d mysql redis rabbitmq backend

# 2. 端到端冒烟（自动注册测试用户 + 提升测试管理员，覆盖 P1+P2 全链路）
agent-python/.venv/Scripts/python.exe scripts/mall_smoke_test.py

# 3. 把自己的账号设为管理员（供后续 admin-vue / 管理端接口使用）
agent-python/.venv/Scripts/python.exe scripts/mall_make_admin.py <你的用户名>
```

实现备注：
- 支付成功统一由 `PaymentSuccessHandler`（CAS 幂等）处理，Mock 支付 / 微信回调 / 主动查单三路共用；
- 微信 V3 未配置（`WECHAT_PAY_ENABLED=false`）时不初始化 SDK，不会在启动时访问微信服务器；
- 秒杀（P3）已实现：`SeckillOrderConsumer` 消费 `mall.order.create.queue`，`MallSweepJob` 额外做秒杀对账；秒杀订单取消/退款走 Lua 回补活动库存。
