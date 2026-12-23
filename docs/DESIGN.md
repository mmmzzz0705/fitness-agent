# Fitness Agent — 系统设计文档

> 版本 v0.1 · 2026-12-23
> 定位：可写进简历的完整项目（架构清晰、可演示、有技术亮点）

---

## 1. 项目概述

面向健身人群的 Web 应用：训练记录（训记模式）+ 训练计划（Keep 模式）+ 饮食记录 + 数据统计 + AI 教练（多 Agent）。

核心差异化：**SpringBoot 业务主服务 + Python 多 Agent 编排服务**，Agent 不止聊天，而是能通过工具调用读写业务数据（查历史、生成计划、记饮食），并具备长期记忆（用户画像 + 语义记忆）。

---

## 2. 技术选型

| 层 | 选型 | 说明 |
|---|---|---|
| 前端 | Vue3 + JS + Vite | 图表用 ECharts |
| 业务服务 | SpringBoot 3.x + Spring Security(JWT) + MyBatis-Plus | 统一入口 / BFF |
| 业务库 | MySQL 8 | 强一致业务数据 |
| 缓存/会话 | Redis 7 | 会话、异步任务状态、限流 |
| Agent 服务 | Python 3.11 + FastAPI + LangGraph | 多 Agent 编排、工具调用、SSE |
| 向量库 | Qdrant | 单容器，无额外依赖 |
| LLM | OpenAI 兼容接口（DeepSeek 等） | 可切换 provider |
| Embedding | OpenAI 兼容 embedding 接口 | 需确认来源，见 §9 |
| 部署 | Docker Compose | 一键起全栈 |

---

## 3. 系统架构

```
┌─────────────────────────────────────────────┐
│           Vue3 SPA (Vite)                    │
│  REST + SSE  ── 统一走 SpringBoot 网关       │
└──────────────────┬──────────────────────────┘
                   │ /api/v1/**  (JWT)
                   ▼
┌─────────────────────────────────────────────┐
│           SpringBoot :8080                   │
│  ├─ 用户/鉴权 (JWT)                          │
│  ├─ 动作库 / 训练记录 / 训练计划              │
│  ├─ 饮食记录 / 身体指标 / 统计                │
│  ├─ Agent 会话代理（SSE 透传）                │
│  ├─ /internal/** 内部 API（供 Python 回调）   │
│  └─ 社区（后置）                             │
│         │                 │                  │
│      MySQL 8          Redis 7                │
└─────────┼─────────────────┼──────────────────┘
          │                 │
          │  内部 HTTP + X-Internal-Token
          ▼
┌─────────────────────────────────────────────┐
│        Python Agent 服务 :8000               │
│  FastAPI + LangGraph                         │
│  ├─ Router 意图路由                          │
│  ├─ Planner / Coach / Analyst / Nutrition    │
│  ├─ 工具调用 → Spring /internal/**           │
│  ├─ 长期记忆（画像 + 语义记忆）               │
│  ├─ RAG → Qdrant                             │
│  └─ LLM（OpenAI 兼容）                       │
│         │                 │                  │
│      Qdrant           MySQL 8（agent_* 表）   │
└─────────────────────────────────────────────┘
```

**边界约定**：
- 业务表（用户/训练/计划/饮食/动作/画像）归 SpringBoot，Python 只能通过 `/internal/**` 访问。
- Agent 自有表（`agent_conversation` / `agent_message` / `agent_memory` / `llm_call_log`）归 Python 直连 MySQL。
- 前端只调 SpringBoot，不直连 Python。SpringBoot 做 SSE 流式转发。

---

## 4. 数据库设计（MySQL）

### 4.1 用户与画像

```sql
CREATE TABLE `user` (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  username      VARCHAR(50)  NOT NULL UNIQUE,
  password_hash VARCHAR(100) NOT NULL,
  nickname      VARCHAR(50),
  avatar_url    VARCHAR(255),
  created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

-- 结构化长期记忆（精确查询：伤病/器械/目标等）
CREATE TABLE user_profile (
  user_id          BIGINT PRIMARY KEY,
  goal             VARCHAR(20),      -- MUSCLE_GAIN / FAT_LOSS / STRENGTH / ENDURANCE / GENERAL
  gender           VARCHAR(10),
  birth_year       INT,
  height_cm        DECIMAL(5,1),
  weight_kg        DECIMAL(5,1),
  experience_level VARCHAR(20),      -- BEGINNER / INTERMEDIATE / ADVANCED
  weekly_frequency TINYINT,          -- 每周训练次数
  equipment        VARCHAR(500),     -- JSON: ["barbell","dumbbell","machine"]
  injuries         VARCHAR(500),     -- 伤病/限制
  preferences      VARCHAR(500),     -- 偏好
  updated_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);
```

### 4.2 动作库

```sql
CREATE TABLE exercise (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  name              VARCHAR(100) NOT NULL,
  name_en           VARCHAR(100),
  primary_muscle    VARCHAR(50)  NOT NULL,   -- 主要肌群
  secondary_muscles VARCHAR(255),            -- 次要肌群
  equipment         VARCHAR(50),             -- barbell/dumbbell/machine/bodyweight/cable
  category          VARCHAR(30),             -- strength/cardio/stretch
  difficulty        TINYINT,
  instructions      TEXT,                    -- 动作要领
  tips              TEXT,                    -- 要点/常见错误
  image_url         VARCHAR(255),
  video_url         VARCHAR(255),
  is_custom         TINYINT NOT NULL DEFAULT 0,
  created_by        BIGINT NULL,
  created_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_muscle (primary_muscle),
  INDEX idx_equipment (equipment)
);
```

### 4.3 训练记录

```sql
-- 一次训练
CREATE TABLE workout_session (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id      BIGINT NOT NULL,
  name         VARCHAR(100),                 -- 如"胸+三头"
  started_at   DATETIME NOT NULL,
  finished_at  DATETIME NULL,
  duration_min INT NULL,
  notes        VARCHAR(500),
  total_volume DECIMAL(12,2) NULL,           -- Σ(weight*reps)，冗余便于统计
  status       VARCHAR(20) NOT NULL DEFAULT 'IN_PROGRESS',  -- IN_PROGRESS/FINISHED/CANCELLED
  created_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_user_time (user_id, started_at)
);

-- 每一组
CREATE TABLE workout_set (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  session_id  BIGINT NOT NULL,
  exercise_id BIGINT NOT NULL,
  set_index   TINYINT NOT NULL,              -- 第几组
  weight_kg   DECIMAL(6,2) NOT NULL DEFAULT 0,
  reps        TINYINT NOT NULL,
  rpe         DECIMAL(3,1) NULL,
  is_warmup   TINYINT NOT NULL DEFAULT 0,
  rest_sec    INT NULL,
  completed   TINYINT NOT NULL DEFAULT 1,
  created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_session (session_id),
  INDEX idx_exercise (exercise_id)
);
```

### 4.4 训练计划

```sql
CREATE TABLE training_plan (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id          BIGINT NOT NULL,
  name             VARCHAR(100) NOT NULL,
  goal             VARCHAR(20),
  start_date       DATE,
  end_date         DATE NULL,
  weeks            TINYINT,
  status           VARCHAR(20) NOT NULL DEFAULT 'DRAFT', -- DRAFT/ACTIVE/COMPLETED/ARCHIVED
  created_by_agent TINYINT NOT NULL DEFAULT 0,
  description      VARCHAR(500),
  created_at       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_user (user_id)
);

CREATE TABLE plan_day (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  plan_id     BIGINT NOT NULL,
  day_index   TINYINT NOT NULL,              -- 计划内第几天
  day_of_week TINYINT NULL,                  -- 1-7
  title       VARCHAR(100),                  -- "推日"/"腿日"
  is_rest     TINYINT NOT NULL DEFAULT 0,
  notes       VARCHAR(255),
  INDEX idx_plan (plan_id)
);

CREATE TABLE plan_exercise (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  plan_day_id   BIGINT NOT NULL,
  exercise_id   BIGINT NOT NULL,
  sort_order    TINYINT NOT NULL,
  target_sets   TINYINT NOT NULL,
  target_reps   VARCHAR(20),                 -- "8-12"
  target_weight DECIMAL(6,2) NULL,
  rest_sec      INT,
  notes         VARCHAR(255),
  INDEX idx_day (plan_day_id)
);
```

### 4.5 饮食

```sql
CREATE TABLE food (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  name           VARCHAR(100) NOT NULL,
  brand          VARCHAR(100) NULL,
  serving_unit   VARCHAR(50),                -- "100g" / "1个"
  serving_size_g DECIMAL(6,1),
  calories       DECIMAL(6,1) NOT NULL,
  protein_g      DECIMAL(5,1) NOT NULL DEFAULT 0,
  carbs_g        DECIMAL(5,1) NOT NULL DEFAULT 0,
  fat_g          DECIMAL(5,1) NOT NULL DEFAULT 0,
  created_by     BIGINT NULL
);

CREATE TABLE diet_record (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT NOT NULL,
  record_date DATE NOT NULL,
  meal_type   VARCHAR(20) NOT NULL,          -- BREAKFAST/LUNCH/DINNER/SNACK
  food_id     BIGINT NULL,
  food_name   VARCHAR(100) NOT NULL,         -- 冗余，允许临时输入
  amount      DECIMAL(6,1) NOT NULL,         -- 份数
  calories    DECIMAL(6,1) NOT NULL,
  protein_g   DECIMAL(5,1) NOT NULL DEFAULT 0,
  carbs_g     DECIMAL(5,1) NOT NULL DEFAULT 0,
  fat_g       DECIMAL(5,1) NOT NULL DEFAULT 0,
  created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_user_date (user_id, record_date)
);
```

### 4.6 身体指标

```sql
CREATE TABLE body_metric (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id      BIGINT NOT NULL,
  record_date  DATE NOT NULL,
  weight_kg    DECIMAL(5,1),
  body_fat_pct DECIMAL(4,1) NULL,
  created_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_user_date (user_id, record_date)
);
```

### 4.7 社区（后置，字段先定）

```sql
CREATE TABLE post (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id    BIGINT NOT NULL,
  content    TEXT,
  images     JSON NULL,
  like_count INT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE post_like (
  post_id  BIGINT NOT NULL,
  user_id  BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (post_id, user_id)
);
```

### 4.8 Agent 表（Python 直连）

```sql
CREATE TABLE agent_conversation (
  id         BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id    BIGINT NOT NULL,
  title      VARCHAR(100),
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  INDEX idx_user (user_id)
);

CREATE TABLE agent_message (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  conversation_id BIGINT NOT NULL,
  role            VARCHAR(20) NOT NULL,      -- USER/ASSISTANT/TOOL
  content         TEXT,
  agent_name      VARCHAR(50) NULL,          -- 哪个子 Agent 产出
  tool_calls      JSON NULL,
  tokens_in       INT NULL,
  tokens_out      INT NULL,
  created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_conv (conversation_id)
);

-- 长期记忆-结构化补充（画像字段之外的事实性记忆）
CREATE TABLE agent_memory (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id           BIGINT NOT NULL,
  memory_type       VARCHAR(30) NOT NULL,    -- PREFERENCE/INJURY/GOAL/FACT
  content           VARCHAR(500) NOT NULL,
  importance        TINYINT NOT NULL DEFAULT 3,
  source_message_id BIGINT NULL,
  created_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_user (user_id)
);

-- 可观测：每次 LLM 调用
CREATE TABLE llm_call_log (
  id                BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id           BIGINT NULL,
  conversation_id   BIGINT NULL,
  agent_name        VARCHAR(50),
  model             VARCHAR(50),
  prompt_tokens     INT,
  completion_tokens INT,
  latency_ms        INT,
  tool_calls        JSON NULL,
  success           TINYINT NOT NULL DEFAULT 1,
  error_msg         VARCHAR(500) NULL,
  created_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);
```

---

## 5. 向量库（Qdrant）集合

| collection | 内容 | payload 关键字段 | 用途 |
|---|---|---|---|
| `exercise_kb` | 动作名+肌群+器械+要领+要点 拼接文本 | `exercise_id`, `muscle` | 动作知识 RAG |
| `knowledge_kb` | 健身知识片段（206 条：训练/技术/营养/补剂/恢复/伤病/特殊人群/体重管理/误区） | `topic` / `category` | 健身问答 RAG |
| `user_memory` | 对话摘要/偏好片段向量 | `user_id`, `memory_type` | 用户语义记忆检索（带 `user_id` 过滤） |

---

## 6. API 设计

### 6.1 对外 REST（SpringBoot，前缀 `/api/v1`，JWT 鉴权）

**认证 / 用户**

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/auth/register` | 注册 |
| POST | `/auth/login` | 登录，返回 JWT |
| GET | `/auth/me` | 当前用户 |
| GET | `/profile` | 获取画像 |
| PUT | `/profile` | 更新画像 |

**动作库**

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/exercises?muscle=&equipment=&keyword=&page=` | 分页检索 |
| GET | `/exercises/{id}` | 详情 |
| POST | `/exercises` | 自定义动作 |
| PUT | `/exercises/{id}` | 修改（仅自定义） |
| DELETE | `/exercises/{id}` | 删除（仅自定义） |

**训练记录**

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/workouts` | 开始一次训练 |
| GET | `/workouts?from=&to=&page=` | 历史列表 |
| GET | `/workouts/{id}` | 详情（含组） |
| PUT | `/workouts/{id}` | 改名/备注 |
| POST | `/workouts/{id}/finish` | 结束训练（算时长/容量） |
| DELETE | `/workouts/{id}` | 删除 |
| POST | `/workouts/{id}/sets` | 加一组 |
| PUT | `/workouts/{id}/sets/{setId}` | 改组 |
| DELETE | `/workouts/{id}/sets/{setId}` | 删组 |

**训练计划**

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/plans` | 列表 |
| POST | `/plans` | 手动创建 |
| GET | `/plans/{id}` | 详情（含 day/exercise） |
| PUT | `/plans/{id}` | 修改 |
| POST | `/plans/{id}/activate` | 设为当前计划 |
| DELETE | `/plans/{id}` | 删除 |

**饮食 / 指标 / 统计**

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/foods?keyword=` | 食物搜索 |
| POST | `/foods` | 自定义食物 |
| GET | `/diets?date=` | 某日饮食 |
| POST | `/diets` | 加一条 |
| DELETE | `/diets/{id}` | 删除 |
| GET | `/diets/summary?date=` | 当日热量/宏量汇总 |
| GET | `/metrics?from=&to=` | 身体指标 |
| POST | `/metrics` | 记录体重/体脂 |
| GET | `/stats/overview?range=30d` | 总览（次数/容量/时长） |
| GET | `/stats/volume?range=` | 容量趋势 |
| GET | `/stats/muscle-distribution` | 肌群分布 |
| GET | `/stats/pr` | 各动作最佳重量/次数 |

**Agent（SSE 代理）**

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/agent/chat` | 对话，SSE 流式返回 |
| GET | `/agent/conversations` | 会话列表 |
| GET | `/agent/conversations/{id}/messages` | 历史消息 |
| DELETE | `/agent/conversations/{id}` | 删除会话 |
| POST | `/agent/plans/generate` | 异步生成计划，返回 taskId |
| GET | `/agent/tasks/{taskId}` | 轮询任务结果 |

**社区（后置）**：`GET/POST /posts`、`POST /posts/{id}/like`

### 6.2 内部 API（SpringBoot `/internal/**`，校验 `X-Internal-Token`）

| 方法 | 路径 | 供 Agent 使用 |
|---|---|---|
| GET | `/internal/users/{userId}/profile` | 读画像 |
| PUT | `/internal/users/{userId}/profile` | 更新画像字段 |
| GET | `/internal/users/{userId}/workouts?from=&to=` | 查训练历史 |
| GET | `/internal/users/{userId}/workout-summary?days=30` | 聚合摘要 |
| GET | `/internal/exercises?keyword=&muscle=` | 动作检索 |
| GET | `/internal/exercises/{id}` | 动作详情 |
| POST | `/internal/users/{userId}/plans` | 写入 Agent 生成的计划 |
| GET | `/internal/users/{userId}/diets/summary?date=` | 饮食汇总 |
| POST | `/internal/users/{userId}/diets` | 记饮食 |
| GET | `/internal/users/{userId}/stats/overview?range=` | 统计概览 |
| GET | `/internal/users/{userId}/stats/pr` | 最佳记录 |

### 6.3 SSE 事件协议

```
event: agent
data: {"agent":"Analyst"}

event: tool_call
data: {"name":"get_workout_history","args":{"days":30}}

event: tool_result
data: {"name":"get_workout_history","result":{...}}

event: token
data: {"content":"你最近"}

event: done
data: {"conversationId":1,"messageId":42,"tokensIn":1200,"tokensOut":300}

event: error
data: {"message":"..."}
```

---

## 7. Agent 设计（简历核心）

### 7.1 LangGraph 编排

```
START
  │
  ▼
load_context     读画像(Spring) + 检索语义记忆(Qdrant) + 最近消息
  │
  ▼
router           LLM 结构化输出意图：plan | coach | analyst | nutrition | chat
  │
  ├──▶ planner   工具：get_profile / get_workout_history / get_exercises / create_training_plan
  ├──▶ coach     工具：search_knowledge(RAG) / get_exercise_detail / get_profile
  ├──▶ analyst   工具：get_workout_history / get_stats_overview / get_stats_pr / get_body_metrics
  ├──▶ nutrition 工具：get_diet_summary / search_food / log_diet / get_profile
  └──▶ chat      直接回答
  │
  ▼
persist          落库 message + 写 llm_call_log
  │
  ▼
extract_memory   (异步) 抽取事实 → 更新画像 / agent_memory / Qdrant user_memory
  │
  ▼
END
```

State：

```python
class AgentState(TypedDict):
    user_id: int
    conversation_id: int
    messages: list[BaseMessage]
    profile: dict
    memories: list[str]
    intent: str
    agent: str
    final_answer: str
```

子 Agent 统一用 `create_react_agent` 或手写 ReAct 循环（bind_tools → tool 执行 → 再调 LLM），工具全部是 httpx 调 Spring `/internal/**`。

### 7.2 长期记忆

| 层 | 存储 | 写入时机 | 读取时机 |
|---|---|---|---|
| 结构化画像 | MySQL `user_profile` | 用户手动编辑 / Agent 抽取更新 | 每次对话 `load_context` |
| 事实记忆 | MySQL `agent_memory` | 对话后异步抽取（偏好/伤病/目标） | `load_context` 取最近 N 条 |
| 语义记忆 | Qdrant `user_memory` | 对话摘要向量化 | 当前问题向量检索 top-k（`user_id` 过滤） |

抽取方式：对话结束后用一次轻量 LLM 调用，结构化输出 `{facts:[{type,content}], profile_updates:{...}, summary}`，写库 + 向量化。失败不影响主流程。

### 7.3 RAG

- 动作库导入时批量 embedding → `exercise_kb`。
- 健身知识预置 206 条（`docs/data/fitness_kb/*.json`）→ `knowledge_kb`。
- `search_knowledge(query, top_k=5)`：两集合分别检索合并，返回带来源的片段。

### 7.4 可观测

- 每次 LLM 调用写 `llm_call_log`（model / tokens / latency / tool_calls / 成功与否）。
- 通过 LangChain callback 统一埋点，不侵入业务代码。
- 简历可讲：如何定位"Agent 答错是检索问题还是 prompt 问题"。

### 7.5 异步计划生成

`POST /agent/plans/generate` → 创建 task（Redis 存状态）→ 后台跑 Planner → 完成后写 `training_plan`（DRAFT 状态）→ 前端轮询 `GET /agent/tasks/{taskId}` 或 SSE 推送。避免长请求超时。

---

## 8. 前端页面（Vue3 + Vite + ECharts）

| 路由 | 页面 | 要点 |
|---|---|---|
| `/login` `/register` | 登录注册 | JWT 存 localStorage |
| `/` | Dashboard | 今日训练、最近记录、快捷入口、本周统计 |
| `/workout` | 训练记录 | 开始训练 → 选动作 → 加组（重量/次数/RPE）→ 完成 |
| `/workout/:id` | 训练详情 | 组列表编辑 |
| `/exercises` | 动作库 | 肌群/器械筛选、搜索、详情抽屉 |
| `/plans` | 计划 | 列表、详情、激活、"AI 生成计划"入口 |
| `/stats` | 统计 | 容量趋势、肌群分布、PR、体重曲线 |
| `/diet` | 饮食 | 按餐次记录、当日汇总环图 |
| `/coach` | AI 教练 | 会话列表 + 对话，SSE 逐字渲染 + tool 调用卡片 |
| `/profile` | 我的 | 画像表单、身体指标 |
| `/community` | 社区 | 后置 |

---

## 9. 待确认 / 风险

| 项 | 说明 | 建议 |
|---|---|---|
| **Embedding 来源** | DeepSeek 无 embedding API；RAG 需要 | 用第三方 OpenAI 兼容 embedding（如硅基流动 BGE-m3）或本地 `bge-m3`（Ollama/onnx），需主人定 |
| 动作库种子数据 | 自建 200+ 动作费时 | 用 GitHub 开源 `free-exercise-db`（~800 动作，含肌群/器械/说明/图）导入 |
| 食物库种子数据 | 饮食记录需要 | 先用开源 CSV（USDA / 中国食物成分表）导入 Top 200 常见食物 |
| 社区功能 | 纯 CRUD 无亮点 | 放最后；时间不够可砍，换打磨 Agent |
| Python 直连 MySQL | 多一个连接源 | 仅限 `agent_*` / `llm_call_log` 表，边界写进文档即可 |
| SSE 经 Spring 转发 | 需注意流式缓冲 | 用 `SseEmitter` + `WebClient` 流式读取，关闭响应缓冲 |

---

## 10. 里程碑与验收

| 阶段 | 内容 | 验收 |
|---|---|---|
| M0 | monorepo 骨架、docker-compose（mysql/redis/qdrant）、JWT 登录 | 能注册登录，三服务健康检查通过 |
| M1 | 动作库导入 + 训练记录 CRUD + 统计接口 | 能记录一次完整训练并在前端看到 |
| M2 | 训练计划 + 饮食记录 + 身体指标 | 业务闭环，统计图表可看 |
| M3 | Python Agent：单 Agent + 工具调用 + SSE 流式 | 对话能查到真实训练数据并流式返回 |
| M4 | LangGraph 多 Agent + 长期记忆 + RAG | 4 类意图正确路由，画像能跨会话记住 |
| M5 | 种子数据、部署脚本、架构文档、演示录屏 | 一键起 + 演示脚本可跑通 |
| M6(可选) | 社区 / 打卡 | — |

---

## 11. 简历亮点提炼（写简历时用）

1. **双栈解耦架构**：SpringBoot 负责强一致业务，Python(LangGraph) 负责 Agent 编排，内部 API + token 隔离，SSE 流式网关。
2. **多 Agent 协作**：Router 意图路由 + 4 个领域 Agent，各自绑定工具集，工具回调业务 API 实现"读写业务数据"而非纯聊天。
3. **三层长期记忆**：结构化画像（MySQL）+ 事实记忆（MySQL）+ 语义记忆（Qdrant 向量检索），对话后异步抽取更新。
4. **RAG**：动作库/健身知识向量化，回答带来源。
5. **可观测性**：LLM 调用全链路日志（token/耗时/tool 链），可定位检索 vs prompt 问题。
6. **流式体验**：SSE 输出 token + tool 事件，前端逐字渲染与工具调用可视化。
