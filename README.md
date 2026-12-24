# Fitness Agent

训练记录 + 训练计划 + 饮食记录 + AI 教练（多 Agent）。
SpringBoot 业务主服务 + Python(LangGraph) Agent 服务 + Vue3 前端。

完整设计见 [docs/DESIGN.md](docs/DESIGN.md)。

## 目录

```
fitness-agent/
├── docker-compose.yml     # MySQL 8.4(3307) + Redis 7(6380) + Qdrant(6333)
├── docs/
│   ├── DESIGN.md          # 系统设计文档
│   └── sql/schema.sql     # 全量表结构（首次启动自动导入）
├── backend-spring/        # SpringBoot 3.3 + JWT + MyBatis-Plus
├── agent-python/          # FastAPI + LangGraph（M0 为健康检查骨架）
└── frontend-vue/          # Vue3 + Vite + vue-router + axios
```

## 环境要求

- JDK 21、Maven 3.8+
- Node 22+、npm
- Python 3.11+
- Docker + Docker Compose
- 本机 Ollama（embedding 用 `bge-m3`，M3 起才需要）

## 启动

### 方式一：全栈 Docker（一键起）

在项目根目录建 `.env`（至少填 `LLM_API_KEY`，可选 `LLM_MODEL`、`LLM_BASE_URL`、`OLLAMA_BASE_URL`），然后：

```bash
docker compose up -d --build
```

- 前端 http://localhost:8088（nginx 反代 `/api` 并支持 SSE）
- 后端 http://localhost:8080（Swagger: http://localhost:8080/swagger-ui.html）
- Agent http://localhost:8000
- 首次启动 MySQL 自动导入 17 张表 + 1324 个动作；Flyway 自动执行 `V2__seed_foods` 灌入食物库
- 宿主机 Ollama 需运行 `ollama serve` 并已 `ollama pull bge-m3`，容器通过 `host.docker.internal:11434` 访问
- 向量库需在首次启动后构建：在宿主机 `cd agent-python && .venv/Scripts/python.exe ../scripts/build_rag.py`（`.env` 里 `QDRANT_URL=http://localhost:6333`）
- 演示数据：`agent-python/.venv/Scripts/python.exe scripts/seed_demo.py`

### 方式二：本地开发（三个终端）

```bash
docker compose up -d
```

| 服务 | 端口 | 账号 |
|---|---|---|
| MySQL | 3307 | root / root123，库 `fitness` |
| Redis | 6380 | 无密码 |
| Qdrant | 6333 | — |

首次启动会自动执行 `docs/sql/schema.sql`。

### 1.5 导入种子数据（首次需执行一次）

```bash
# 动作库：1324 个中文动作（中文名 + 中文要领）
python scripts/import_exercises_zh.py
docker exec -i fitness-mysql mysql -uroot -proot123 --default-character-set=utf8mb4 fitness < docs/sql/data_exercises_zh.sql

# 食物营养库：68 条常见食物（每 100g 热量/宏量）
docker exec -i fitness-mysql mysql -uroot -proot123 --default-character-set=utf8mb4 fitness < docs/sql/data_foods.sql
```

数据源：动作来自 GitHub `hasaneyldrm/exercises-dataset`（中文名/说明取自 `Fuyannn/exercises-dataset` 的 `index.json`、`text.zh.json`）。图片/GIF 指向 GitHub raw，若加载不出为网络原因，不影响功能。

动作两级分类（`body_part` 大类 / `sub_muscle` 子类，由脚本按 target + 名称关键词自动归类）：

| 大类 | 子类 |
|---|---|
| 胸 | 上胸 / 中胸 / 下胸（按名称 上斜、下斜 判定） |
| 背 | 背阔肌 / 中背 / 下背 / 斜方肌 |
| 肩 | 前束 / 中束 / 后束 / 综合 |
| 手臂 | 二头肌 / 三头肌 / 前臂 |
| 腿臀 | 股四头肌 / 腘绳肌 / 臀肌 / 小腿 / 内收肌 / 外展肌 |
| 核心 | 腹肌 / 腹斜肌 |
| 有氧 | 有氧 |

动作主键固定为数据集原始 id（1–5201），重复导入不会改变已有引用。

### 2. 后端（SpringBoot）

```bash
cd backend-spring
mvn spring-boot:run
```

健康检查：`GET http://localhost:8080/api/v1/health`

### 3. Agent 服务（Python）

```bash
cd agent-python
python -m venv .venv
.venv\Scripts\activate          # Windows
pip install -r requirements.txt
uvicorn app.main:app --port 8000 --reload
```

健康检查：`GET http://localhost:8000/health`

### 4. 前端（Vue3）

```bash
cd frontend-vue
npm install
npm run dev
```

打开 http://localhost:5173 → 注册/登录 → 进入首页（`/api` 已代理到 8080）。

## 接口（M0）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/v1/health` | 健康检查 |
| POST | `/api/v1/auth/register` | 注册 `{username, password, nickname}` |
| POST | `/api/v1/auth/login` | 登录，返回 `{token, user}` |
| GET | `/api/v1/auth/me` | 当前用户（Bearer token） |

M1 新增（均需 Bearer token）：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/v1/exercises?muscle=&equipment=&keyword=&page=&size=` | 动作分页检索 |
| GET/POST/PUT/DELETE | `/api/v1/exercises/{id}` | 动作详情 / 自定义动作 CRUD |
| POST | `/api/v1/workouts` | 开始训练 `{name}` |
| GET | `/api/v1/workouts?from=&to=&page=&size=` | 训练历史 |
| GET | `/api/v1/workouts/{id}` | 详情（含组） |
| PUT/DELETE | `/api/v1/workouts/{id}` | 修改 / 删除 |
| POST | `/api/v1/workouts/{id}/finish` | 结束训练（算时长/容量） |
| POST/PUT/DELETE | `/api/v1/workouts/{id}/sets[/{setId}]` | 组记录增改删 |
| GET | `/api/v1/stats/overview?range=30d` | 总览 |
| GET | `/api/v1/stats/volume?range=30d` | 容量趋势 |
| GET | `/api/v1/stats/muscle-distribution?range=30d` | 肌群分布 |
| GET | `/api/v1/stats/pr` | 各动作最佳记录 |
| GET | `/api/v1/exercises/picker?keyword=` | 按肌群分组的轻量动作列表（添加动作弹窗用） |

M2 新增（均需 Bearer token）：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET/POST | `/api/v1/plans` | 计划列表 / 创建（含 days + exercises） |
| GET/PUT/DELETE | `/api/v1/plans/{id}` | 详情 / 全量更新 / 删除 |
| POST | `/api/v1/plans/{id}/activate` | 设为当前计划 |
| GET/POST | `/api/v1/foods` | 食物搜索 / 自定义食物 |
| GET | `/api/v1/diets/summary?date=` | 某日饮食汇总（按餐次分组） |
| POST/DELETE | `/api/v1/diets[/{id}]` | 添加 / 删除饮食记录 |
| GET/POST | `/api/v1/metrics` | 身体指标列表 / 记录体重体脂（同日期 upsert） |
| GET | `/api/v1/workouts/last-sets?exerciseIds=` | 各动作最近一次训练成绩（上次对照） |
| POST | `/api/v1/workouts/from-plan` | 按计划某天开始训练 `{planId, dayId}`，详情返回 `planDay` 目标 |
| GET | `/api/v1/stats/exercise-history?exerciseId=` | 单动作历史（最大重量 / 1RM 估算 / 容量） |
| PUT | `/api/v1/profile` | 画像含每日饮食目标 `dailyCalories/proteinG/carbsG/fatG` |
| GET/DELETE | `/api/v1/agent/memories[/fact/{id}\|/semantic/{id}]` | 查看 / 删除长期记忆 |
| PUT | `/api/v1/agent/conversations/{id}` | 会话重命名 `{title}` |

M3 新增（均需 Bearer token）：

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/v1/agent/chat` | 对话，SSE 流式返回（`{message, conversationId?}`） |
| GET | `/api/v1/agent/conversations` | 会话列表 |
| GET | `/api/v1/agent/conversations/{id}/messages` | 会话消息 |
| DELETE | `/api/v1/agent/conversations/{id}` | 删除会话 |

内部接口（仅 Python Agent 调用，`X-Internal-Token` 校验）：`/internal/users/{userId}/workouts`、`/workouts/{id}`、`/stats/overview`、`/stats/pr`、`/stats/muscle-distribution`、`/diets/summary`、`/plans`、`/diets`、`/profile`（GET/PUT）、`/internal/exercises`。

M4 新增：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET/PUT | `/api/v1/profile` | 用户画像（训练目标/水平/频率/器械/伤病/偏好） |

Agent SSE 新增事件：`agent`（路由结果 `{agent, label}`）、`reset`（工具调用异常自动重试时清空已输出内容）；`done` 增加 `agent/label` 字段。

### 3.1 Agent 配置

复制 `agent-python/.env.example` 为 `.env`，填写 `LLM_API_KEY`（OpenAI 兼容接口，默认 DeepSeek `deepseek-flash`）。工具调用通过 `X-Internal-Token` 回调 Spring `/internal/**`。

### 3.2 构建 RAG 向量库（M4，首次执行一次）

依赖本机 Ollama（`ollama serve` + 已拉取 `bge-m3`）与 Qdrant 容器：

```bash
cd agent-python
.venv/Scripts/python.exe ../scripts/build_rag.py
```

会重建 Qdrant 集合：`exercise_kb`（1324 个动作要领）、`knowledge_kb`（206 条健身知识：训练原则/动作技术/营养/补剂/恢复/伤病与安全/特殊人群/体重管理/常见误区）、`user_memory`（用户语义记忆，运行时写入）。

只更新健身知识库（不动动作库，耗时约 1 分钟）：

```bash
cd agent-python
.venv/Scripts/python.exe ../scripts/import_knowledge.py
```

知识条目源文件在 `docs/data/fitness_kb/*.json`（字段：`id/category/title/content/keywords/source`），新增条目后重跑上面的脚本即可。

## 商城（Mall）

设计文档见 [docs/MALL-DESIGN.md](docs/MALL-DESIGN.md)。后端 P0–P2 已落地：商品/购物车/地址/优惠券、普通订单（主单 + 子单）、Mock 支付 + 微信支付 V3、超时关单（RabbitMQ 延迟队列 + 定时兜底）、退款、虚拟权益。

- `docker compose up -d` 自动启动 RabbitMQ（5672，管理台 http://localhost:15672，默认 fitness / fitness123）
- Flyway 自动执行 `V3__mall.sql`（表结构 + `user.role`）与 `V4__seed_mall.sql`（演示商品/秒杀场次/优惠券模板）
- 管理员：先注册账号，再执行 `agent-python/.venv/Scripts/python.exe scripts/mall_make_admin.py <username>`
- 端到端冒烟（P1+P2）：

```bash
agent-python/.venv/Scripts/python.exe scripts/mall_smoke_test.py
```

- 支付默认 `MALL_PAY_MOCK_ENABLED=true` 走 Mock 支付；接入微信支付 V3 时设置 `WECHAT_PAY_ENABLED=true` 及 `WECHAT_PAY_*` 环境变量（`docker-compose.yml` 已预留）
- 秒杀：管理端 `admin-vue` 配置场次并「预热」（写入 Redis 库存 + 生成动态路径），用户端 `/seckill` 抢购；压测前可在 `application.yml` 关闭 `fitness.mall.seckill.captcha-enabled`
- 管理后台 `admin-vue`：独立 Vue3 + Element Plus 项目，`docker compose up -d --build admin-vue` 后访问 http://localhost:8089（账号需先 `mall_make_admin.py` 提升为 ADMIN）
- 压测（JMeter）：`agent-python\.venv\Scripts\python.exe scripts\loadtest\run_loadtest.py seckill`（1000 并发抢 100 件）/ `normal`（200 并发普通下单），方案见 [docs/LOADTEST.md](docs/LOADTEST.md)，实测报告见 [docs/LOADTEST-REPORT.md](docs/LOADTEST-REPORT.md)
- 微信支付 V3 切换指南（商户资料、回调、验签、退款、排查）见 [docs/WECHAT-PAY-V3.md](docs/WECHAT-PAY-V3.md)

## 里程碑

| 阶段 | 内容 | 状态 |
|---|---|---|
| M0 | 骨架 + docker-compose + JWT 登录 | ✅ |
| M1 | 动作库导入 + 训练记录 + 统计 + 前端页面 | ✅ |
| M2 | 训练计划 + 饮食记录 + 身体指标 | ✅ |
| M3 | Python Agent：工具调用 + SSE 流式 + 教练页 | ✅ |
| M4 | 多 Agent 编排 + 长期记忆 + RAG | ✅ |
| P1 | 工程化：全栈 Docker / Flyway / Swagger / traceId / 测试 + CI / 上下文裁剪 / 前端拆包 / 日历视图 / 自定义动作 | ✅ |

## 测试与 CI

```bash
cd backend-spring && mvn test          # 后端单元测试（WorkoutService / 1RM 估算）
cd agent-python && .venv/Scripts/python.exe -m pytest tests -q   # Python 测试（路由解析 / 动作分类）
cd frontend-vue && npm run build       # 前端构建
```

GitHub Actions：`.github/workflows/ci.yml` 在 push / PR 时跑上述三项。

## 其它

- 数据库迁移：Flyway（`backend-spring/src/main/resources/db/migration`），已有库自动 baseline，新迁移用 `V3__xxx.sql`
- 日志：每请求 `X-Trace-Id` 响应头 + 日志 `[traceId]`，异常统一记录堆栈
- 接口文档：http://localhost:8080/swagger-ui.html
| M3 | Python Agent：工具调用 + SSE | 待做 |
| M4 | 多 Agent 编排 + 长期记忆 + RAG | 待做 |
| M5 | 种子数据 + 部署 + 文档 | 待做 |
