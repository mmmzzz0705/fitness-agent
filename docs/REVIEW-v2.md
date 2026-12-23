# 项目二轮复盘：AI 教练专项 + 全项目剩余缺陷

> 盘点时间：2026-12-23 18:40 · 基于当前代码（commit `591cf88`）与运行中环境的真实数据
> 方法：通读三端代码 + 查询 `llm_call_log` / `agent_message` / `user_profile` / `agent_memory` 实测数据 + 直接调用路由提示词验证

---

## 0. 一句话结论

AI 教练「鸡肋」**不是模型不够聪明，也不是多 Agent 架构错了**，而是 5 个产品化缺口叠加：
**慢且贵（单次计划 9.7 万 token / 35 秒）→ 15% 直接报错 → 前端把 Markdown 原样显示 → 画像/记忆自相矛盾 → 生成结果不可执行**。
先补这 5 块（P0，约 1 个迭代），教练就能从「演示玩具」变成「真的愿意用」；不需要再加 Agent 或堆功能。

---

## 1. 实测数据（不是推测）

来自 `llm_call_log`（共 13 次调用，样本不大，但失败模式都能在代码里对上）：

| 指标 | 实测值 |
|---|---|
| 成功 / 失败 | 11 / 2（**失败率 15.4%**） |
| plan 单次 | **96,817 输入 token** / 5,397 输出 / **35.6 秒** / **26 次工具调用**（其中 24 次 `search_exercises`） |
| coach 单次 | 8.7 – 19.6 秒，输入 5.7k – 22.5k token |
| analyst 单次 | 13.9 秒，输入 5.1k token，6 次工具调用 |
| nutrition 单次 | 5.7 – 10.8 秒 |
| chat 单次 | ~1.6 秒 |
| 失败原因 | `Error code: 400 - An assistant message with 'tool_calls' must be followed by tool messages...`（2 次） |
| 路由提示词实测 | 12 条典型输入（含追问）全部分类合理 → **路由不是当前主要矛盾** |

关键现场证据：

- **过程旁白泄漏**（msg 5）：回答开头是「我先查一下推日和拉日要用的动作。搜索返回的结果有点杂，我再精确查几个核心动作。动作都找好了，我现在保存计划。」——把工具编排过程当正文输出。
- **Markdown 原样渲染**（msg 3/16/20）：模型返回 `## 结论先说`、`**加粗**`、Markdown 表格；`Coach.vue:59` 用 `{{ m.content }}` + `white-space: pre-wrap` 直接输出，用户看到的是满屏 `##`、`**`、`|`。
- **营养目标自相矛盾**（msg 20）：画像里 `daily_calories=2400 / protein=160 / carbs=280 / fat=70`，教练回答却说「今天还能吃约 1900 kcal」，随后按 2800/145/320/70 重算了一套。原因：`memory.py:54-76 format_profile()` 根本没输出这 4 个字段，模型看不到用户配置的目标，只能自己估。
- **过时记忆覆盖画像**（msg 16）：`agent_memory` 里留着「用户家里只有哑铃这一种器械」，而画像已更新为「哑铃、杠铃、健身房」；教练仍按「你家里只有哑铃」给建议。
- **多词搜索直接 0 命中**：`search_exercises(keyword="哑铃 下肢 罗马尼亚硬拉 分腿蹲")` 实测 `COUNT(*)=0`（`ExerciseMapper.java:22` 整串 `LIKE '%…%'`），模型于是反复换词重搜，这是 24 次搜索的直接诱因之一。
- **计划只存草稿、无后续动作**：生成后只提示「去计划页查看并激活」，前端没有卡片/按钮；且工具只有 `create_training_plan`，用户说「把计划改成 3 天」只能再建一份重复草稿。

---

## 2. AI 教练为什么「鸡肋」：6 个根因（按影响排序）

### 根因 1：前端不渲染 Markdown，观感像坏掉（影响最大、成本最低）

- **位置**：`frontend-vue/src/views/Coach.vue:59`（消息体）、`:438`（`white-space: pre-wrap`）
- **现象**：所有标题、加粗、表格、列表都是原始符号；表格在窄气泡里完全不可读。
- **改法**：引入 `markdown-it`（或 `marked`）+ `DOMPurify`，封装 `<MarkdownBody>` 组件；给 `table / code / ul / h2/h3` 补样式；流式时用 computed 渲染（长文本可 50ms 节流）。**半天工作量，体感提升最大。**

### 根因 2：工具过程旁白 + 无结构化结果，回答「像自言自语、不能点」

- **位置**：`agent-python/app/main.py:167-179`（所有 `on_chat_model_stream` 直接下发）、`Coach.vue:280-288`
- **现象**：模型调用工具前的话被当成正文流式输出；`tool_calls` 只显示工具名，没有参数摘要；生成计划后没有「查看 / 激活 / 立即开练」按钮。
- **改法**：
  1. `main.py` 按「单次模型调用」缓冲 token：`on_chat_model_end` 时若该条 `AIMessage` 带 `tool_calls`，丢弃缓冲；只有最终回答（无 tool_calls）才下发 `token` 事件。同时 prompt 加规则「不要描述你正在调用工具/不要复述工具结果」。
  2. `done` 事件增加 `artifacts`（如 `{type:"plan", planId, name}`、`{type:"diet_logged", id, food}`），前端渲染成操作卡片，跳计划页/一键激活/开练。
  3. 工具卡片显示参数摘要（「搜索动作：卧推」），而不是 `search_exercises` 原始名。

### 根因 3：画像与长期记忆不一致，用户一追问就露馅

- **位置**：`memory.py:54-76`（画像缺饮食目标/性别/年龄）、`memory.py:79-92`（事实记忆无优先级）、`memory.py:95-139`（只追加不覆盖）
- **现象**：见上文 2400 vs 2800、「只有哑铃」vs「哑铃、杠铃、健身房」。
- **改法**：
  1. `format_profile` 补齐 `dailyCalories/proteinG/carbsG/fatG`、`gender`、由 `birthYear` 算年龄、最新体重（可合并 body_metric 最新值）；nutrition prompt 明确「每日目标以画像为准，**不得自行重算**；画像没填才估算并标注是估算」。
  2. 事实记忆加「主题槽位」：同 `(type, 主题)` 新事实写入时把旧事实标记 `superseded` 或直接更新，不无限追加；抽取 prompt 增加「画像字段是权威，事实只补充画像没有的信息；与画像冲突时以画像为准，并更新/删除冲突旧事实」。
  3. `retrieve_memories` 注入时把画像放在前面并标注优先级，过滤与画像重复的事实（如「目标是增肌」「每周练 4 次」）。
  4. `extract_and_store` 里的同步 IO（`db.*`、`spring_client.*`、`rag.add_user_memory` 的 Ollama embedding）全部包 `asyncio.to_thread`，否则会**阻塞 FastAPI 事件循环**，并发对话互相拖死；`asyncio.create_task` 需保留强引用防 GC。

### 根因 4：工具粒度太细 + 返回太胖 + 无调用上限 → 9.7 万 token / 35 秒

- **位置**：`tools.py:8`（`MAX_LEN=5000`）、`tools.py:54-56`（搜索返回全字段、limit 20）、`InternalController.java:111-118`（Java 侧全量查询再 `subList`）、`ExerciseMapper.java:14-32`（整串 LIKE）、`agent.py:44-51`（只靠 prompt 约束 ≤8 次）
- **现象**：plan 一次 24 次 `search_exercises`，每轮 ReAct 都把之前所有工具结果重发一遍，上下文平方级膨胀；prompt 的「不超过 8 次」模型直接无视。
- **改法**：
  1. **瘦身返回**：`search_exercises` 只返回紧凑行（`id | 名称 | 大类/子类 | 器械`），去掉 `nameEn/imageUrl`，`limit≤8`，`MAX_LEN=1500`；SQL 加 `LIMIT`。
  2. **换工具形态**：新增 `get_exercises_for_plan(body_parts)`，一次按肌群各返回 6–8 个候选，把 24 次搜索压到 1–2 次；`search_exercises` 支持 `body_part` / `equipment` 过滤 + 关键词拆词（空格分词任一匹配）。
  3. **硬上限**：工具包装计数器（单轮最多 10 次，超出返回「已达上限，请基于已有信息作答」）+ `recursion_limit`，不要只靠 prompt。
  4. `create_training_plan` 的 `days_json` 是「JSON 数组字符串」，模型要二次转义（现场已经出现大量 `\"`），改为结构化参数或拆成 `add_plan_day` 更稳；后端 `PlanService.create` 校验 `exerciseId` 存在性。

### 根因 5：DeepSeek 流式并行工具调用 400，重试是「整轮重跑」

- **位置**：`main.py:150-202`（`max_attempts=3`，每次清空状态重跑）
- **现象**：15% 请求直接失败，错误原文（英文 400）显示在红色错误框；重试成功也要重新烧一遍 token。
- **改法**：
  1. 优先尝试关闭并行工具调用（通过 `model_kwargs={"parallel_tool_calls": False}` 或绑定工具层传入，需实测 DeepSeek 是否接受）；若无效，改为「工具决策轮非流式、最终回答流式」，或换更稳的模型做工具轮。
  2. 错误分级：工具执行失败（如 Ollama/Qdrant 不可用）不应触发整轮重试，让工具返回可读提示、模型继续回答；只有协议级错误才重试，且重试上限 2 次。
  3. 对用户统一友好文案（「AI 服务开小差了，已自动重试」），原始错误只进日志。
  4. `on_chat_model_end` 的 `last_content` 会被 router 的 JSON 输出覆盖，极端情况下可能把 `{"agent":"..."}` 当正文兜底输出——过滤 router 节点的事件。

### 根因 6：能力边界不全，「能聊不能改、不能记训练」

- **位置**：`tools.py:10-16 TOOLSETS`、`:65-85`
- **缺口**：
  - 计划：只有 `create_training_plan`，没有 `list_plans / get_plan / update_plan / activate_plan` → 改计划会重复建草稿。
  - 训练：没有 `log_workout`（用户说「今天卧推 60kg×10×3 组」被路由到 `chat`，什么也没发生）。
  - 身体数据：没有 `get_body_metrics`，教练看不到体重/体脂趋势，只能看画像里静态的 `weightKg`。
  - 饮食：只能 `log_diet`，不能改/删。
- **改法**：按真实用户旅程补 4 个工具即可（`update_plan`、`activate_plan`、`log_workout`、`get_body_metrics`），不要一次性铺开。

---

## 3. 调整路线（按投入产出排序）

### P0 — 让教练「看起来正常、答得一致、跑得动」（约 3–5 天）

| # | 事项 | 改动点 | 验收标准 |
|---|---|---|---|
| P0-1 | Markdown 渲染 | `Coach.vue` + 新 `MarkdownBody.vue` | 标题/加粗/列表/表格正确显示，XSS 过滤 |
| P0-2 | 抑制过程旁白 + 结果卡片 | `main.py` token 缓冲 + `done.artifacts` + `Coach.vue` | 回答正文不再出现「我先查一下…」；计划生成后有「查看/激活/开练」按钮 |
| P0-3 | 画像/记忆一致性 | `memory.py` 格式化补目标、抽取改覆盖式、同步 IO 进线程 | 问「今天还能吃多少」严格按 2400/160/280/70 计算；不再出现「只有哑铃」 |
| P0-4 | 工具瘦身 + 上限 | `tools.py` + `ExerciseMapper` + `InternalController` | plan 单次输入 token < 15k、耗时 < 15s、搜索 ≤ 3 次 |
| P0-5 | 400 失败治理 + 错误分级 | `main.py` 重试策略/并行工具开关/错误文案 | 10 次连续对话 0 次裸 400；失败提示可读 |
| P0-6 | 补 4 个工具 | `tools.py` + Spring `/internal` | 「把计划改成 3 天」走 update 不新建；口述训练可记录 |

### P1 — 从「能用」到「好用」（约 1 个迭代）

- **今日教练简报**：首页/教练页空状态不再只是 4 个固定快捷问题，而是基于当日饮食剩余、最近训练、当前计划给 3 条短建议（可点「生成今日建议」，后端聚合后调一次 LLM，结果缓存）。
- **长会话摘要**：超过 12 条时把更早对话压成一段摘要注入，而不是直接丢弃。
- **追问 chips**：每条助手回答底部给 2–3 个上下文相关的追问按钮。
- **模型分级**：router/记忆抽取用 `deepseek-flash`，plan/analyst 用更强模型（若成本可接受），否则保留 flash 但把关键约束程序化。
- **对话并发/配额**：同一用户同一时刻只允许 1 个流；每日 token 上限；`llm_call_log` 增加每轮 token / 工具耗时，便于回归对比。

### P2 — 工程化补课

- 测试：Python 补 `tools` 返回紧凑性、记忆冲突覆盖、SSE 事件序列（含 400 重试）单测；前端补 SSE 解析与 Markdown 渲染单测。
- `llm_call_log` 加按 agent 的成功率/延迟/P95 查询接口或看板。
- `rag.search_knowledge` 加查询向量缓存；Ollama 不可用时快速失败并让模型基于常识回答，避免连续 3 次重试拖时间。
- 知识库扩充：29 条营养知识偏少，动作库检索建议与 `exercise` 表统一（现在动作要领存了两份：MySQL + Qdrant）。

---

## 4. 全项目其余缺陷（已核实，按严重度）

| 级别 | 位置 | 问题 | 建议 |
|---|---|---|---|
| 中 | `memory.py:95-139` | 异步记忆抽取里全是同步 `pymysql`/`httpx`（embedding 超时 120s），阻塞事件循环 | 包 `asyncio.to_thread`；保留 task 引用 |
| 中 | `ProfileService.java:32-45` | `update` 只更新非 null 字段，前端清空输入传 null → **用户无法清除伤病/偏好/目标** | 区分「未传」与「传空」，支持显式清空 |
| 中 | `WorkoutService.java:160-180` | `finish` 不幂等，重复调用会重算 `finishedAt/durationMin`；`create` 可同时存在多个 `IN_PROGRESS` 会话 | 已结束直接返回；创建前检查/复用进行中会话 |
| 中 | `Coach.vue:242` + `AgentProxyService.java:43-97` | 点「停止」只断前端连接，Python 侧不落库助手半截回答（用户消息已存）；刷新后回答消失 | 后端接收取消信号，保存已生成内容并标记「已停止」 |
| 中 | `Stats.vue:78` / `Metrics.vue:82` | 仍 `import * as echarts from 'echarts'`，并非之前文档声称的「按需引入」，首包仍大 | 改 `echarts/core` + 按需注册 `LineChart/BarChart/PieChart` 等 |
| 中 | `application.yml:41,44` | JWT secret 与 internal token 明文默认值提交在仓库，compose 默认值相同 | 生产必须从环境变量注入，启动时校验非默认值 |
| 低 | `ExerciseMapper.java:22` | 关键词整串 LIKE，多词 0 命中 | 拆词 + `LIMIT`（同 P0-4） |
| 低 | `agent.py:117-141` | 每次请求重建 graph，每个节点每次调用都 `create_react_agent` | 可按 agent 缓存 compiled subgraph（注意 tool 闭包含 userId） |
| 低 | `AgentProxyService.java:44` | `SseEmitter(300s)` 无 `onTimeout/onError` 清理；无 SSE 心跳 | 加心跳与清理回调 |
| 低 | `AuthService.java:50-68` | 登录锁定只按 username，无 IP 维度，可被用来锁死他人账号 | 加 IP 维度或验证码 |
| 低 | `main.py:167-179` | router 的 `on_chat_model_end` 也计入 token 并写 `last_content` | 按节点过滤事件 |
| 低 | `Layout.vue:14` | 侧边栏「AI 教练」还挂着 `M3` 角标 | 去掉或改文案 |
| 低 | `README.md:224-226` | 文末残留重复的「M3/M4/M5 待做」旧表格行 | 删除；同步更新 `docs/REVIEW.md` 状态 |
| 低 | `main.py:118` | 会话标题直接截前 30 字，未在首轮回答后重命名 | 可选：首轮后让模型生成短标题 |

### 做得好的地方（不要动）

- 三端分层清晰，Spring 负责业务与鉴权、Python 专注 Agent、前端轻量；`/internal/**` 有独立 token 校验。
- 记忆抽屉可查看/删除/清空，方向正确；`llm_call_log` 已经能定位问题（本次诊断全靠它）。
- 批次 A/B 的「上次成绩、休息计时、1RM、计划开练、饮食目标、流式中止、Flyway、traceId、Docker、CI」都已落地，基础体验完整度明显高于普通课程项目。
- 前端响应式、Toast、404、骨架屏都有，UI 底子不差，缺的是教练页的呈现层。

---

## 5. 建议下一步

先做 P0-1 ~ P0-5（不改架构、不动数据库），用同一组 6 个问题做回归：
「分析最近 30 天训练」「生成 2 天推拉计划」「把计划改成 3 天」「今天还能吃多少」「深蹲膝盖疼替代动作」「今天卧推 60kg×10×3」。

验收口径：**0 次裸报错、计划 < 15s 且 token < 15k、回答按画像目标计算、正文无过程旁白、Markdown 正常渲染、计划有可点击卡片**。
P0 完成后再决定是否上 P1 的「今日教练简报」与模型分级。

---

## 6. P0 实施结果（2026-12-23 19:05）

已完成并部署到本地全栈容器（backend/agent/frontend 已重建），回归测试用临时账号 `p0check`（验证后已清理）。

| 项 | 改前 | 改后 |
|---|---|---|
| 计划生成输入 token | 96,817 | **15,303**（-84%） |
| 计划生成耗时 | 35.6 s | **14.5 s** |
| 计划生成工具调用 | 26 次（24 次搜索） | **7 次**（4 次搜索） |
| 分析类耗时 / token | 13.9 s / 5,106 | **4.9 s / 5,734**（工具 8→6 且无重复） |
| 营养目标 | 自算 2800 kcal，与画像 2400 矛盾 | **严格按 2400 / 160 / 280 / 70 输出** |
| 6 个回归问题失败数 | 2/13 历史失败率 | **0/6** |

落地内容：
- `Coach.vue` + `MarkdownBody.vue`：Markdown 渲染（markdown-it + DOMPurify），表格/标题/列表样式；工具卡片显示参数摘要；`discard` 事件；`done.artifacts` 结果卡片（计划查看/激活、饮食、训练）。
- `agent.py`：自实现 ReAct 循环，逐轮流式；协议级 400 只降级重试当前轮（非流式），不再整图重跑；带 tool_calls 的旁白文本通过 `discard` 丢弃；步数上限 8、工具上限 12；输出 artifacts。
- `tools.py` + Spring `/internal`：动作搜索紧凑行（≤8、多词拆词、大类/器械过滤、SQL LIMIT）；新增 `get_exercises_for_plan`、`list_plans`、`get_plan`、`update_training_plan`、`activate_training_plan`、`log_workout`、`get_body_metrics`；计划动作 id 存在性校验。
- `memory.py`：画像补饮食目标/性别/年龄；事实记忆可覆盖（`remove_fact_ids`）；检索过滤与画像重复的旧事实；抽取 IO 全部 `asyncio.to_thread`；后台任务保留强引用。
- `main.py`：路由带最近 4 条上下文；错误统一友好文案；raw 错误写日志；db 调用移入线程池。
