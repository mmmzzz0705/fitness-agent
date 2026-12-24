# 商城压测方案（JMeter）

对应设计文档 [MALL-DESIGN.md](MALL-DESIGN.md) 第 14 节；最近一次实测结果见 [LOADTEST-REPORT.md](LOADTEST-REPORT.md)。

## 1. 目标与验收指标

| 场景 | 目标 |
|---|---|
| 秒杀 | **1000 并发抢 100 件**：恰好 100 单成功、0 超卖、0 重复下单（同一用户最多 1 单）、P99 < 500ms、0 个 5xx |
| 秒杀最终一致 | 压测后 30s 内：`mall_seckill_record` 无 `RESERVED` 残留、`mall_outbox` 无 `PENDING/FAILED`、Redis 库存 = 0、`sold` = 100、库存流水合计 = -100、Redis + sold + RESERVED = 活动库存 |
| 普通下单 | **200 并发各下 1 单**（SKU 1004）：200 单全部成功、库存扣减量 = 成功数 × 件数、库存流水合计一致、无超卖、无重复订单 |

## 2. 脚本清单（`scripts/loadtest/`）

| 文件 | 作用 |
|---|---|
| `run_loadtest.py` | 一键执行：准备数据 → 运行 JMeter → 验收，输出 JTL / HTML 报告 / 验收报告 |
| `prepare_seckill_test.py` | 注册/登录 1000 个压测用户（`loadtest_u0001..`），创建管理员与**独立秒杀场次**（默认库存 100、每人限购 1）、调用预热接口，生成 `data/seckill-users.csv` 与 `data/seckill-run.json` |
| `prepare_normal_test.py` | 注册/登录 200 个压测用户（`loadtest_n0001..`）并为每人准备收货地址，记录 SKU 初始库存快照，生成 `data/normal-users.csv` 与 `data/normal-run.json` |
| `mall-seckill.jmx` | JMeter 计划：1000 线程 / ramp-up 1s / 循环 1；CSV Data Set、Header Manager（JSON + Bearer）、Synchronizing Timer（集合点，1000）、POST 秒杀下单、JSR223 断言（提取业务码/订单状态并区分预期失败）、Summary Report |
| `mall-normal-order.jmx` | 普通下单 200 线程，POST `/api/v1/mall/orders`，其余结构同上 |
| `verify_seckill.py` | 解析 JTL（成功率、响应码/业务码分布、P50/P95/P99、吞吐）+ 校验 MySQL/Redis 不变量（订单数、去重用户、重复下单、`sold`、库存流水、Redis 库存与已购人数、outbox、每个成功请求的异步结果 key 指向已生成订单），输出 Markdown 报告，失败时退出码非 0 |
| `verify_normal.py` | 解析 JTL + 校验 SKU 库存扣减、库存流水、订单号可追溯、实付金额、outbox，输出 Markdown 报告 |
| `lt_common.py` | 公共工具：HTTP 调用、注册/登录、MySQL 连接、内置极简 Redis RESP 客户端（仅读 `GET/HLEN`，不引入 redis-py）、分位数计算 |

产物都在 `scripts/loadtest/data/`（已加入 `.gitignore`，CSV 含 token 不入库）：
`*-users.csv`、`*-run.json`、`*-result-<tag>.jtl`、`*-report-<tag>/index.html`（JMeter HTML Dashboard）、`*-verify-report-<tag>.md`、`jmeter-*.log`。

## 3. 环境准备

### 3.1 启动依赖（首次会自动执行 V3/V4 迁移）

```bash
docker compose up -d mysql redis rabbitmq backend
```

> 后端容器已设置 `TZ=Asia/Shanghai`（与 MySQL 的 `TZ=Asia/Shanghai` 及 seed 数据一致）。若缺失，JVM 默认 UTC 会让 `LocalDateTime.now()` 比库内时间慢 8 小时，秒杀会全部返回「秒杀尚未开始」，订单超时时间也会错位。

### 3.2 压测参数（放宽限流与线程/连接池）

压测目标是验证库存与一人一单逻辑，而不是验证限流阈值；同时 1000 并发来自同一 IP，默认 `ip-per-10s=50` 会直接 429。用环境变量覆盖后重启 backend：

```bash
# 生产默认值保持不变：user-per-10s=5, ip-per-10s=50, DB_POOL_MAX=10, TOMCAT_THREADS_MAX=200
MALL_SECKILL_USER_PER_10S=1000 MALL_SECKILL_IP_PER_10S=100000 \
DB_POOL_MAX=100 SERVER_TOMCAT_THREADS_MAX=1000 \
docker compose up -d backend
```

| 环境变量 | 生产默认 | 压测值 | 说明 |
|---|---|---|---|
| `MALL_SECKILL_RATE_LIMIT_ENABLED` | `true` | `true`（可设 `false` 完全关闭） | 压测保持开启并抬高阈值，顺带压到限流 Lua 路径 |
| `MALL_SECKILL_USER_PER_10S` | `5` | `1000` | 每用户 10s 限流（每个压测用户只发 1 次，不会触发） |
| `MALL_SECKILL_IP_PER_10S` | `50` | `100000` | 每 IP 限流（压测客户端同 IP，必须抬高） |
| `MALL_SECKILL_CAPTCHA_ENABLED` | `false` | `false` | 验证码（默认已关） |
| `DB_POOL_MAX` | `10` | `100` | Hikari 最大连接数（≤ MySQL `max_connections`） |
| `SERVER_TOMCAT_THREADS_MAX` | `200` | `1000` | Tomcat 工作线程 |

压测完成后执行 `docker compose up -d backend`（不带上述变量）即可恢复默认值。

### 3.3 JMeter

- 本机已安装在 `D:/JavaTools/apache-jmeter-5.6.3`（也可用 `JMETER_HOME` 或 `--jmeter-dir` 指定）。
- **推荐让 JMeter 在与后端同一 Docker 网络内运行**（`run_loadtest.py` 默认方式）：复用后端已拉取的 `eclipse-temurin:21-jre` 镜像挂载 JMeter 目录，无需本机 JDK/JMeter 参与，且绕开 Docker Desktop（Windows）`localhost:8080` 端口转发——实测该转发在 1000 并发下会给每个请求叠加约 700ms 的额外延迟（详见报告）。
- 若本机已装 JMeter 并想直连 `localhost:8080`，加 `--local`（同样可用下面的手动命令）。

## 4. 一键执行

```bat
:: 秒杀：1000 并发抢 100 件
agent-python\.venv\Scripts\python.exe scripts\loadtest\run_loadtest.py seckill

:: 普通下单：200 并发各下 1 单（SKU 1004）
agent-python\.venv\Scripts\python.exe scripts\loadtest\run_loadtest.py normal
```

常用选项：`--users 1000 --stock 100 --sku-id 1001`、`--skip-prepare`（复用已有 CSV 与场次）、`--local`（本机 JMeter 直连）、`--tag NAME`（输出文件后缀，默认时间戳）、`--jmeter-dir PATH`、`--network NAME`。

每次 `seckill` 准备都会**新建一个独立场次**（新 `itemId`、独立活动库存），旧场次保留在库中但互不影响；重复压测无需清理数据。

## 5. 手动分步执行（等价命令）

```bash
# 1) 准备数据（Windows 下用反斜杠路径；脚本会打印场次/活动 id 与 pathToken）
agent-python/.venv/Scripts/python.exe scripts/loadtest/prepare_seckill_test.py --users 1000 --stock 100

# 2) 同网络容器运行 JMeter（Git Bash 需 MSYS_NO_PATHCONV=1；cmd/PowerShell 去掉该前缀）
MSYS_NO_PATHCONV=1 docker run --rm --network fitness-agent_default \
  -v "D:/JavaTools/apache-jmeter-5.6.3:/jmeter:ro" -v "D:/java项目/fitness-agent:/work" -w /work \
  eclipse-temurin:21-jre java -Xms1g -Xmx2g -Dfile.encoding=UTF-8 -jar /jmeter/bin/ApacheJMeter.jar \
  -n -t scripts/loadtest/mall-seckill.jmx \
  -l scripts/loadtest/data/seckill-result.jtl \
  -e -o scripts/loadtest/data/seckill-report \
  -j scripts/loadtest/data/jmeter-seckill.log \
  -Jhost=backend -Jport=8080 -Jthreads=1000 -Jloops=1 \
  -JcsvFile=scripts/loadtest/data/seckill-users.csv \
  -Jhttpclient4.max_pool_size=1500 \
  -Jsample_variables=userId,requestId,bizCode,orderStatus,orderMsg

# 3) 验收（解析 JTL + MySQL/Redis 校验，输出 Markdown 报告）
agent-python/.venv/Scripts/python.exe scripts/loadtest/verify_seckill.py \
  --jtl scripts/loadtest/data/seckill-result.jtl
```

普通下单把脚本/文件名换成 `prepare_normal_test.py`、`mall-normal-order.jmx`、`normal-users.csv`、`verify_normal.py`，`-Jthreads=200`，`-Jsample_variables=userId,requestId,bizCode,orderNo,orderMsg`。

> 注意：`-Jsample_variables=...` 必须通过命令行（或 `jmeter.properties`）传入，`TestPlan.sample_variables` 在非 GUI 模式下不生效；缺失时 JTL 里 `bizCode/requestId` 列为空，`verify_*.py` 会因「成功样本数 = 0」判失败。
> JMeter `-e -o` 要求报告目录不存在或为空，重复运行请换目录名（一键脚本用 `--tag` 自动处理）。

## 6. 实测结果摘要（2026-12-24，本机 Windows + Docker Desktop）

完整报告见 [LOADTEST-REPORT.md](LOADTEST-REPORT.md)。

| 场景 | 结果 | 关键数字 |
|---|---|---|
| 秒杀 1000 并发抢 100 件 | ✅ 25/25 项通过 | 成功 100 / 业务失败 409 共 900 / 5xx 0 / 429 0；总耗时 1.17s，吞吐 857 req/s；平均 86ms，P95 315ms，**P99 379ms**，最大 400ms；DB 订单 100、去重用户 100、重复下单 0；Redis 库存 0、已购用户 100、`sold` 100、流水合计 -100、无 `RESERVED`、outbox 无残留；100 个成功请求的异步结果 key 全部指向已生成订单 |
| 普通下单 200 并发 × 1 件 | ✅ 17/17 项通过 | 200/200 成功；库存 600 → 400（扣减 200）；流水 200 条合计 -200；订单实付均 97.00（89 + 8 运费）；无重复订单；outbox 1.0s 收敛；平均 1715ms / P99 3343ms（同 SKU 行锁串行化，属预期，见下） |

## 7. 压测中发现并修复的问题

| 问题 | 现象 | 原因 | 修复 |
|---|---|---|---|
| 容器时区错位 | 1000 个请求全部返回 400「秒杀尚未开始」 | backend 容器 JVM 默认 UTC，`LocalDateTime.now()` 比 MySQL（`TZ=Asia/Shanghai`）慢 8 小时 | `docker-compose.yml` 为 backend / agent 增加 `TZ: Asia/Shanghai` |
| 并发新增收货地址死锁 | 200 用户并发创建地址大量 HTTP 500 | `AddressService.clearDefault` 无条件 `UPDATE ... WHERE user_id=? AND is_default=1`，无匹配行时对 `idx_address_user` 加间隙锁，并发 INSERT 互相死锁（`Deadlock found when trying to get lock`） | 先 `selectCount` 确认存在默认地址再 UPDATE；补 `AddressServiceTest` 3 个用例（后端单测 15 → 18） |
| 宿主机直连延迟失真 | 同样 1000 并发，直连 `localhost:8080` 时平均 1330ms / P99 1871ms；同网络容器执行平均 86ms / P99 379ms | Docker Desktop（Windows）`localhost` 端口转发在 1000 并发连接下叠加约 700ms（空接口 `/api/v1/health` 1000 并发实测平均 691ms） | 压测客户端放进同一 Docker 网络执行（`run_loadtest.py` 默认） |
| 普通下单同 SKU 高延迟 | 200 并发同买 SKU 1004：平均 1715ms / P99 3343ms | `UPDATE mall_sku SET stock = stock - n WHERE stock >= n` 持有 SKU 行锁直到事务提交（含订单/子单/明细/流水/状态日志/outbox 多次写入与提交 fsync），200 个事务在同一行上串行 | 属 DB 条件扣减的预期代价（正确性优先）；见第 8 节优化方向 |

## 8. 可选优化方向（未实施，按需选择）

- **缩短普通下单事务持锁时间**：把非关键写入（状态日志、outbox 构造）移到锁外或合并 SQL；或热点 SKU 改走 Redis 预扣（同秒杀方案）。
- **Redis 连接池**：当前 `StringRedisTemplate` 使用 Lettuce 单条共享连接；并发更高时可加 `commons-pool2` 并配置 `spring.data.redis.lettuce.pool.max-active=64`，进一步降低 P99。
- **秒杀热路径合并 Redis 往返**：目前每个请求约 7~8 次 Redis 往返（路径校验、黑名单 ×2、限流 ×2、幂等、预扣、结果），可合并为 1~2 个 Lua；场次/活动元数据可加本地缓存，去掉每请求 2 次 DB 查询。
- **业务失败降噪**：900 个 409 目前每个都打一条 WARN 日志（`GlobalExceptionHandler`），高并发秒杀下会刷日志，可按错误码分级（400/409 降为 DEBUG）。
- **更长压测**：用 `-Jloops=N` 或 `-Jrampup` 持续压测观察 Redis/MySQL 连接与 GC；秒杀场景受库存约束，压测结束后需重新准备新场次。

## 9. 常见问题

| 现象 | 处理 |
|---|---|
| 大量 429 / `verify` 报「压测期间无限流(429=0)」失败 | 后端未放宽限流：按 3.2 节带环境变量重启 backend（`MALL_SECKILL_IP_PER_10S` 必须调大或 `MALL_SECKILL_RATE_LIMIT_ENABLED=false`） |
| 全部 400「秒杀尚未开始」 | backend 容器时区不是 `Asia/Shanghai`（`docker exec fitness-backend date` 检查），或场次已过期（重新 `prepare_seckill_test.py`） |
| 全部 403「秒杀入口已失效」 | `pathToken` 与场次不匹配：CSV 与 `seckill-run.json` 不是同一次准备生成的，重新执行准备脚本 |
| 准备脚本报 `POST /mall/addresses -> HTTP 500` | 旧版本 `AddressService` 死锁 bug，已修复并重建镜像（`docker compose up -d --build backend`） |
| `verify` 报 `bizCode` 全为空、成功数 0 | 运行 JMeter 时漏传 `-Jsample_variables=...` |
| JMeter 报 `Cannot write to ... as folder is not empty` | `-o` 报告目录已存在，换目录或删除旧目录 |
| 压测用户/场次需要清理 | 压测数据使用 `loadtest_` 前缀与 `loadtest-` 场次名，可按前缀清理（见下） |

清理示例（可选，仅清理压测产生数据）：

```sql
-- 删除压测场次与记录（先看再删）
DELETE FROM mall_seckill_record WHERE user_id IN (SELECT id FROM `user` WHERE username LIKE 'loadtest\_%');
DELETE FROM mall_order_item WHERE order_id IN (SELECT id FROM mall_order WHERE user_id IN (SELECT id FROM `user` WHERE username LIKE 'loadtest\_%'));
DELETE FROM mall_sub_order WHERE user_id IN (SELECT id FROM `user` WHERE username LIKE 'loadtest\_%');
DELETE FROM mall_order WHERE user_id IN (SELECT id FROM `user` WHERE username LIKE 'loadtest\_%');
DELETE FROM mall_seckill_item WHERE session_id IN (SELECT id FROM mall_seckill_session WHERE name LIKE 'loadtest-%');
DELETE FROM mall_seckill_session WHERE name LIKE 'loadtest-%';
```

> 压测会真实扣减 SKU 库存（普通下单场景），如需恢复演示数据请重置 `mall_sku.stock`（V4 初始值：1004 = 800）。
