# 商城压测报告（2026-12-24）

压测方案与复现步骤见 [LOADTEST.md](LOADTEST.md)。本报告为最终代码（含时区修复、地址死锁修复）在本地环境的一次完整实测结果，由
`scripts/loadtest/run_loadtest.py` 自动产出（JTL 指标 + MySQL/Redis 不变量校验 + Markdown 报告）。

## 0. 测试环境

| 项 | 配置 |
|---|---|
| 宿主机 | Windows，Docker Desktop（WSL2），16 逻辑核 |
| 应用 | `fitness-backend` 容器（eclipse-temurin:21-jre，Spring Boot 3.3），`TZ=Asia/Shanghai` |
| 中间件 | MySQL 8.4（容器）、Redis 7（容器）、RabbitMQ 3.13（容器） |
| 压测工具 | Apache JMeter 5.6.3，运行在**同一 Docker 网络**的临时 `eclipse-temurin:21-jre` 容器中（`-Xms1g -Xmx2g`，HttpClient4 `max_pool_size=1500`） |
| 压测参数 | `MALL_SECKILL_USER_PER_10S=1000`、`MALL_SECKILL_IP_PER_10S=100000`、`MALL_SECKILL_CAPTCHA_ENABLED=false`、`DB_POOL_MAX=100`、`SERVER_TOMCAT_THREADS_MAX=1000` |
| 场景参数 | 秒杀：1000 线程 / ramp-up 1s / 循环 1 / Synchronizing Timer 集合点，活动库存 100、每人限购 1；普通下单：200 线程集合点，SKU 1004（单价 89.00，运费 8.00），每人 1 件 |

## 1. 秒杀：1000 并发抢 100 件

- 场次：`loadtest-1224-114856`（sessionId=7，itemId=9，库存 100，每人限购 1）
- 结论：**通过（25/25 项）**

### 性能指标

| 指标 | 数值 |
|---|---|
| 样本数 | 1000 |
| 抢购成功（QUEUED） | 100 |
| 业务失败（409 已抢光/超限购） | 900 |
| 限流（429） | 0 |
| 5xx | 0 |
| 总耗时 | 1.17 s |
| 吞吐量 | 856.9 req/s |
| 平均 / P50 / P95 / P99 / 最大 | 86 / 14 / 315 / 379 / 400 ms |
| 响应码分布 | `{'409': 900, '200': 100}` |
| 业务码分布 | `{'409': 900, '0': 100}` |

### 一致性校验

| 检查项 | 结果 | 详情 |
|---|---|---|
| 压测样本数 = 线程数 | ✅ | 1000 / 1000 |
| 5xx 响应数为 0 | ✅ | 0 |
| 无 JMeter 判定的非预期响应 | ✅ | 0 |
| 压测期间无限流(429=0) | ✅ | 0 |
| 抢购成功数 = 活动库存（不多不少） | ✅ | 100 / 100 |
| 成功响应均为 QUEUED 排队 | ✅ | {'QUEUED': 100} |
| P99 < 500ms | ✅ | 379ms |
| DB 秒杀订单数 = 活动库存 | ✅ | 100 / 100 |
| DB 下单用户去重数 = 活动库存 | ✅ | 100 / 100 |
| 同一用户无重复下单 | ✅ | 0 个用户重复 |
| 预扣记录总数 = 成功请求数（无多余预扣） | ✅ | 100 / 100 |
| 预扣记录全部为 CREATED | ✅ | 100 / 100 |
| 无 RESERVED 残留 | ✅ | 0 |
| 无 CANCELLED 补偿记录 | ✅ | 0 |
| DB sold = 活动库存 | ✅ | 100 / 100 |
| 库存流水条数 = 活动库存 | ✅ | 100 / 100 |
| 库存流水合计 = -活动库存 | ✅ | -100 |
| 秒杀订单实付金额正确 | ✅ | 期望 99.00，实际 99.00（满 99 包邮） |
| Redis 剩余库存 = 0 | ✅ | 0 |
| Redis 已购用户数 = 活动库存 | ✅ | 100 / 100 |
| 库存不变量 Redis + sold + RESERVED = 活动库存 | ✅ | 0 + 100 + 0 = 100 |
| outbox 无 PENDING 残留 | ✅ | 0 |
| outbox 无 FAILED 事件 | ✅ | 0 |
| 成功请求的异步结果均指向已生成订单 | ✅ | 100 / 100 |
| 异步链路收敛时间 ≤ 等待上限 | ✅ | 0.0s |

### 结论

- **0 超卖**：DB 秒杀订单 100 单、去重用户 100、`sold` = 100、库存流水合计 -100、Redis 库存 0，五处口径完全一致；
- **0 重复下单**：`uk_seckill_item_user(item_id, user_id)` 与 Lua 限购计数共同保证，无同一用户多单；
- **恰好 100 个成功**：其余 900 个请求在 Lua 预扣阶段即被拒绝（409「手慢了，商品已抢光」），没有产生多余预扣记录；
- **异步链路**：100 个 `QUEUED` 请求的结果 key 全部指向已生成的秒杀订单，outbox 无残留，无 `RESERVED` 需要补偿；
- **性能**：P99 379ms（目标 < 500ms），P50 仅 14ms（大部分失败请求快速返回）。

## 2. 普通下单：200 并发 × 1 件（SKU 1004）

- SKU：1004（原味 300g，89.00），压测前库存 600
- 结论：**通过（17/17 项）**

### 性能指标

| 指标 | 数值 |
|---|---|
| 样本数 | 200 |
| 下单成功 | 200 |
| 总耗时 | 3.38 s |
| 吞吐量 | 59.3 req/s |
| 平均 / P95 / P99 / 最大 | 1715 / 3144 / 3343 / 3367 ms |
| 响应码分布 | `{'200': 200}` |
| 业务码分布 | `{'0': 200}` |

### 一致性校验

| 检查项 | 结果 | 详情 |
|---|---|---|
| 压测样本数 = 线程数 | ✅ | 200 / 200 |
| 5xx 响应数为 0 | ✅ | 0 |
| 无 JMeter 判定的非预期响应 | ✅ | 0 |
| 无限流(429=0) | ✅ | 0 |
| 下单成功数 = 压测用户数 | ✅ | 200 / 200 |
| JTL 成功样本均带订单号 | ✅ | 200 / 200 |
| DB 普通订单数 = 成功数 | ✅ | 200 / 200 |
| JTL 订单号均可在 DB 查到 | ✅ | 200 / 200 |
| 无重复订单号 | ✅ | 0 |
| SKU 库存扣减量 = 成功数 × 件数 | ✅ | 600 → 400，扣减 200 |
| SKU 库存非负（无超卖） | ✅ | 400 |
| 库存流水条数 = 成功数 | ✅ | 200 / 200 |
| 库存流水合计 = -成功数 × 件数 | ✅ | -200 |
| 订单实付金额正确 | ✅ | 期望 97.00，实际 97.00（89 + 8 运费） |
| outbox 无 PENDING 残留 | ✅ | 0 |
| outbox 无 FAILED 事件 | ✅ | 0 |
| outbox 收敛时间 ≤ 等待上限 | ✅ | 1.0s |

### 结论与说明

- **正确性全部满足**：200 单全部成功，库存 600 → 400，流水合计 -200，无超卖、无重复、金额正确。
- **延迟偏高属预期**：同 SKU 并发下单时 `UPDATE mall_sku SET stock = stock - n WHERE stock >= n` 持有该 SKU 行锁直到事务提交（事务内还有主单/子单/明细/流水/状态日志/outbox 写入与提交 fsync），200 个事务在同一行上串行，因此延迟随并发线性上升。该场景验收目标是库存正确与无超卖，未设 P99 门槛；如需降低延迟可按 [LOADTEST.md](LOADTEST.md) 第 8 节缩短事务或热点 SKU 走 Redis 预扣。

## 3. 对比数据：为什么压测客户端要放进 Docker 网络

同一套代码、同一 1000 并发秒杀场景，仅改变 JMeter 运行位置：

| 执行方式 | 平均 | P95 | P99 | 最大 | 说明 |
|---|---|---|---|---|---|
| 宿主机直连 `localhost:8080`（Docker Desktop 端口转发） | 1330ms | 1822ms | 1871ms | 1894ms | 空接口 `/api/v1/health` 1000 并发实测平均 691ms，转发层是主要瓶颈 |
| 同 Docker 网络容器执行（`http://backend:8080`） | 86ms | 315ms | 379ms | 400ms | 真实应用处理耗时 |

两次运行的业务结果完全一致（100 成功 / 900 个 409 / 0 超卖 / 0 重复），差异全部来自 Docker Desktop（Windows）的 `localhost` 端口转发，因此一键脚本默认采用容器内执行。

## 4. 压测发现并修复的问题

| # | 问题 | 发现方式 | 修复 |
|---|---|---|---|
| 1 | backend 容器 JVM 默认 UTC，`LocalDateTime.now()` 比 MySQL（`TZ=Asia/Shanghai`）慢 8 小时，秒杀全部返回「秒杀尚未开始」，订单超时时间也会错位 | 首次压测 1000 个请求全部 400 | `docker-compose.yml` 为 backend / agent 增加 `TZ: Asia/Shanghai` |
| 2 | 多用户并发新增收货地址触发 InnoDB 间隙锁死锁（`Deadlock found when trying to get lock`）→ HTTP 500 | 普通下单压测准备阶段 200 用户并发建地址 | `AddressService.clearDefault` 先确认存在默认地址再 UPDATE；新增 `AddressServiceTest` 3 个用例 |
| 3 | 宿主机直连 Docker Desktop 端口转发导致 1000 并发下叠加 ~700ms 延迟 | 对比 `/health` 与同网络容器执行 | 压测客户端同网络执行（`run_loadtest.py` 默认） |

## 5. 产物

- 一键执行：`agent-python\.venv\Scripts\python.exe scripts\loadtest\run_loadtest.py seckill`（或 `normal`）
- 每次运行产出：`scripts/loadtest/data/<scene>-result-<tag>.jtl`、`<scene>-report-<tag>/index.html`（JMeter HTML Dashboard）、`<scene>-verify-report-<tag>.md`
- 压测数据（CSV 含 token）不入 git；清理 SQL 见 [LOADTEST.md](LOADTEST.md) 第 9 节
