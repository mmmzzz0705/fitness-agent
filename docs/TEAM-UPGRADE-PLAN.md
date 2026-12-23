# 团队技术能力提升计划（8 周导师制）

> 配套：《ENGINEERING-STANDARDS.md》（规范与质量把控手册）
> 对象：3–8 人全栈/后端小团队 · 导师：Tech Lead / 资深开发
> 周期：8 周 · 每周投入约 4–5 小时（分享 0.5h + 实战 3h + Review 会 1h）
> 教材：**本项目真实代码**，不另起玩具项目

---

## 1. 目标（可验证，不喊口号）

| 维度 | 8 周后应达到 |
|---|---|
| 工程防线 | 三端 lint + CI 门禁上线；前端有测试；新增代码覆盖率 ≥ 60% |
| 个人能力 | 每人独立完成 ≥ 1 个跨端/跨层实战课题；能按 P0/P1/P2 写出带理由的 Review 意见 |
| 团队机制 | 轮值主审 + 周五 Review 例会 + 评审尺度校准跑起来 |
| 可复用资产 | 规范手册、PR 模板、8 份主题分享纪要、1 套 Agent 评测用例 |
| 质量趋势 | P0 级 Review 问题数/PR 下降；PR 平均有效改动 ≤ 400 行；首轮响应 < 24h |

**不做的事**：不刷算法题、不脱离项目做 demo、不搞个人排名、不把培训与绩效直接挂钩。

---

## 2. 机制设计

### 2.1 角色

| 角色 | 职责 |
|---|---|
| 导师（Tech Lead / 资深） | 出题、示范、把关；每周 1v1 15 分钟反馈；Review 时写"问题+原因+改法"三件套 |
| 轮值主审（每周 1 人轮换） | 初审本周 PR、汇总问题、主持周五 Review 例会、记录共识 |
| 学员 | 认领 1 个实战课题；每周至少认真 Review 2 个同伴 PR；周五分享 1 次 |

### 2.2 每周固定节奏

| 时间 | 内容 | 产出 |
|---|---|---|
| 周一 30min | 主题分享：原理 10min + 本仓库真实反例 15min + 本周任务 5min | 分享纪要（5 条要点，进 `docs/` 或团队知识库） |
| 周二–周四 | 实战任务：改真实代码，按 PR 模板提 PR | 1 个 ≤ 400 行 PR |
| 周三 30min | Office Hour / 结对：卡住的人带着问题来 | 问题清单 |
| 周五 60min | Code Review 例会：过本周 PR；15 分钟评审尺度校准；选 1 个最佳 PR 展示 | 评论记录 + 本周共识 1 条 |

### 2.3 导师怎么带（比课程表更重要）

1. **提问优先于给答案**：先问"这里失败时会发生什么？谁会看到？"，让学员自己推导。
2. **每条 Review 写清三件套**：问题是什么、为什么是问题（会出什么故障/违反哪条规范）、建议怎么改。
3. **每次只聚焦 1–2 个改进点**：其余标 P2，避免一次 20 条把人淹没。
4. **同一类问题不重复第三次**：第三次出现就升级为规范条目，写进 `ENGINEERING-STANDARDS.md` 并用 lint 固化。
5. **公开表扬好代码**：周五例会展示 1 个最佳 PR，讲清楚好在哪里。
6. **允许犯错，不允许隐瞒**：线上问题复盘对事不对人，产出是"哪道防线漏了"。

---

## 3. 八周课程表

> 每周格式：目标 → 阅读材料（真实文件）→ 实战任务（二选一）→ 验收标准 → 导师点评点

### 第 1 周：可读性 —— 函数、命名、组件拆分

- **目标**：能识别并拆掉"上帝组件/上帝函数"，理解"小函数 + 清晰命名"的价值。
- **阅读**：`frontend-vue/src/views/Coach.vue`（660 行）、`WorkoutDetail.vue`（482 行）、`agent-python/app/agent.py`（`stream_agent` 主循环）。
- **实战（二选一）**：
  - A. 把 `Coach.vue` 的会话管理 / SSE 流式 / 记忆抽屉逻辑抽成 composable（如 `useChatStream`、`useMemories`），模板只保留渲染。
  - B. 把 `WorkoutDetail.vue` 的"更换动作"弹窗抽成独立组件 `ExerciseSwapDialog.vue`。
- **验收**：目标文件 < 300 行；行为无回归（手工清单 + 至少 2 个单测覆盖抽出的纯函数）；PR ≤ 400 行。
- **导师点评点**：有没有改变原有行为？有没有引入隐式共享状态？抽出的 composable 能不能单独测？

### 第 2 周：错误处理与可观测性

- **目标**：分清"可降级失败"与"必须上抛的失败"，让线上问题可定位。
- **阅读**：`agent-python/app/memory.py:53,97,127,133,173,184,191,198`、`main.py:211-219`、`agent.py:219,259,276`、`backend-spring/.../GlobalExceptionHandler.java`（正面示例）。
- **实战**：
  - 给 Agent 服务接入 `logging` 配置，替换 `print` / `traceback.print_exc()`；
  - 25 处 `except Exception` 逐处分类：可降级 → `logger.warning(..., exc_info=True)`；关键路径 → 上抛或返回明确错误；
  - 加请求级 `trace_id`，贯穿 `main → agent → tools` 的日志。
- **验收**：`grep -rn "except Exception" agent-python/app` 不再出现 `pass`/`return` 静默吞；日志含 `user_id` / `conv_id`；`pytest` 全绿。
- **导师点评点**：为什么"吞异常"会让 AI 教练看起来正常、实际在丢记忆？日志打太多和打太少分别有什么问题？

### 第 3 周：分层与契约 —— Controller / Service / DTO

- **目标**：理解分层边界，能用类型化契约替代弱类型 `Map`。
- **阅读**：`InternalController.java`（274 行 / 7 依赖）、`WorkoutService.java`（重点 `requireSession`、`lastSets`）、`PlanService.java`（`requireOwned`、`saveDays`）、`PlanServiceTest` 缺口。
- **实战**：
  - 拆 `InternalController`：保留薄 Controller + 新增 `InternalQueryService` / 复用既有业务 Service，Controller 只做参数绑定与 `Result` 包装；
  - 把 3 个 `Map<String, Object>` 接口换成 record VO；
  - 状态字面量（`"IN_PROGRESS"` / `"FINISHED"`）换枚举（DB 仍存字符串，保证兼容）。
- **验收**：Controller 行数减半、无新增 `Map<String, Object>` 返回、编译通过、新增/更新单测。
- **导师点评点**：如何在不破坏现有前端/Agent 调用的前提下改内部结构？"归属校验"为什么必须留在 Service 而不是 Controller？

### 第 4 周：数据访问与性能

- **目标**：理解连接管理、N+1、分页上限对稳定性的影响。
- **阅读**：`agent-python/app/db.py`（`_conn()` 每条 SQL 新建连接）、`WorkoutService.addSet`（每次查全量再取 max 算 setIndex）、`PlanService.detail`（内存分组）、`StatsMapper.java`、`ExerciseMapper.java`。
- **实战**：
  - `db.py` 引入连接池（如 `DBUtils.PooledDB`）或统一连接封装，禁止每次查询新建连接；
  - 消除 1 处明显低效查询（如 `addSet` 用 `SELECT MAX(set_index)`，或为列表接口补索引并给出 `EXPLAIN` 前后对比）；
  - 给所有列表接口统一分页上限，并补测试。
- **验收**：脚本或日志证明连接被复用；优化项有前后对比记录；单测覆盖边界。
- **导师点评点**：为什么连接池不是"加了就完事"（连接泄漏/超时/最大连接数怎么配）？什么时候不该过早优化？

### 第 5 周：测试与重构

- **目标**：把测试当重构的安全网，学会测行为而不是测实现。
- **阅读**：现有 2 个 Java 测试类、3 个 Python 测试文件（`test_p0.py` 是好的纯函数测试样例）。
- **实战**：给以下任选两处补测试，并在测试保护下做一次小重构：
  - `PlanService.saveDays`：不存在的动作 id → 400；他人自定义动作 → 403；空 days；排序号递增；
  - `WorkoutService.createFromPlan`：计划不属于当前用户 → 403；day 不属于 plan → 404；
  - `memory.extract_and_store`：LLM 返回非 JSON / Markdown 包裹 / 字段缺失时不崩溃。
- **验收**：新增 ≥ 8 个用例，覆盖异常路径；接入 JaCoCo / pytest-cov 看到覆盖率变化。
- **导师点评点**：这个测试为什么会在重构时误报？哪些断言其实在测实现细节？

### 第 6 周：安全与防御式编程

- **目标**：理解本项目已做的安全加固，并把修复固化为回归测试。
- **阅读**：`docs/SECURITY-AUDIT.md`、`AuthService.java`（登录锁定/限流）、`JwtAuthFilter.java`、`InternalTokenFilter.java`、`MarkdownBody.vue`（DOMPurify）、`SecurityConfig.java`。
- **实战**：
  - 把审计中的关键修复写成回归测试：越权访问他人计划/训练/自定义动作 → 403；内部接口无 token → 401；登录连续失败触发锁定；
  - 再找 1 个新隐患并修复（例如某处未校验的输入/日志泄漏/越权路径）。
- **验收**：安全用例进 CI；PR 描述含威胁分析（谁能触发、影响什么、如何验证）。
- **导师点评点**："校验了参数"不等于"安全"——为什么归属校验必须放在按 id 查询之后、业务动作之前？

### 第 7 周：前端工程化

- **目标**：给前端补上 lint / test / 统一交互的基础设施。
- **阅读**：`frontend-vue/src/api/http.js`、`Coach.vue` 的 SSE 处理、`styles/app.css`（853 行）、`package.json`（无 lint/test 脚本）。
- **实战**：
  - 接入 ESLint（flat config）+ Prettier + Vitest，并写进 CI；
  - 消灭 5 处原生 `confirm()`，统一 Modal / toast；
  - `http.js` 统一错误语义（401 跳登录、网络错误友好提示）。
- **验收**：`npm run lint` / `npm run test -- --run` 通过并进 CI；新增组件/工具测试 ≥ 5 个。
- **导师点评点**：为什么 lint 规则要"先松后紧"？`http.js` 统一错误处理如何避免每个页面重复写 `try/catch`？

### 第 8 周：Agent 工程化（本项目差异化能力）

- **目标**：把 prompt / 工具 / 记忆从"能跑"推进到"可评测、可回归"。
- **阅读**：`agent.py`（ReAct 循环、`discard` 逻辑）、`tools.py`（工具集与上限）、`memory.py`、`rag.py`、`scripts/build_rag.py`、`docs/REVIEW-v2.md`（真实失败案例）。
- **实战**：
  - 建最小评测集（15–20 条输入 → 期望路由 / 期望调用的工具 / 禁止行为），写成脚本或 `pytest -m eval` 一键跑；
  - 建立约定：改 prompt / 工具前先跑评测，PR 里贴前后分数；
  - 检查工具幂等性（重复调用 `log_diet` / `log_workout` 是否产生重复数据），修 1 个评测暴露的问题。
- **验收**：评测脚本可一键运行，输出路由准确率 / 工具命中率 / token 消耗；至少修复 1 个真实问题。
- **导师点评点**：没有评测集的 prompt 改动和"凭感觉调参"有什么区别？工具为什么必须幂等？

---

## 4. 实战课题 Backlog（可直接当练手任务派发）

| 难度 | 课题 | 涉及文件 | 学习点 |
|---|---|---|---|
| 入门 | 给 `PlanService.saveDays` 补异常路径单测 | `PlanService.java` / 新增测试 | 分层测试、Mockito |
| 入门 | 替换 `memory.py` 裸 except 为分类日志 | `agent-python/app/memory.py` | 异常处理、logging |
| 入门 | 合并重复的 `_text_of`，上提 `MAX_HISTORY_MESSAGES` | `main.py` / `agent.py` | 去重、常量管理 |
| 中级 | 拆 `InternalController` → `InternalQueryService` | `internal/InternalController.java` | 分层边界、契约设计 |
| 中级 | `Coach.vue` 抽 `useChatStream` / `useMemories` | `frontend-vue/src/views/Coach.vue` | 组件拆分、可测性 |
| 中级 | `db.py` 接入连接池 | `agent-python/app/db.py` | 资源管理、并发 |
| 中级 | 状态字符串换枚举 | `WorkoutService` / `PlanService` | 类型安全、兼容迁移 |
| 进阶 | 接入 ESLint + Vitest + CI 覆盖率门禁 | `frontend-vue/`、`.github/workflows/ci.yml` | 工程化基建 |
| 进阶 | Agent 评测集 + 工具幂等性修复 | `agent-python/`、`scripts/` | AI 工程化、回归评测 |

---

## 5. 代码评审能力训练（每周五 15 分钟）

**流程**：匿名展示 1 个本周真实 PR → 每人独立写 3 条评论（标 P0/P1/P2）→ 对照导师版 → 讨论差异 → 沉淀 1 条共识。

**要纠正的常见偏差**：

| 偏差 | 纠正方式 |
|---|---|
| 只挑命名/格式，漏掉正确性与边界 | 强制先看：失败路径、越权、并发/重复提交、空数据 |
| 评论只写"改一下"不给理由 | 三件套：问题 + 原因 + 建议改法 |
| 不敢提 P0，怕伤和气 | 对事不对人；P0 是保护团队而不是否定作者 |
| 把个人偏好当规范 | 规范手册里没有的，只能标 P2 并说明是建议 |
| 一次提 20 条淹没作者 | 聚焦 1–2 个关键点，其余 P2 或另开 issue |

---

## 6. 度量看板（月度更新，只看趋势）

| 指标 | 定义 | 基线（2026-12） | 3 个月目标 |
|---|---|---|---|
| PR 平均有效改动行数 | 排除锁文件/种子/纯移动 | 待统计 | ≤ 400 |
| 首轮 Review 响应时长 | 提 PR → 首条评论 | 无统计 | < 24h |
| 新增代码测试覆盖率 | JaCoCo / pytest-cov / Vitest | 未接入 | ≥ 60% |
| 缺陷逃逸数 | 合入后发现需修复的缺陷/月 | 待统计 | 环比下降 |
| P0 级 Review 问题数/PR | 按分级统计 | 待统计 | 下降 |
| Agent 评测通过率 | 第 8 周建立的评测集 | 未建立 | ≥ 85% |

> 只公布团队汇总数据，**不统计个人排名**，不与绩效直接挂钩，避免为了指标刷数据。

---

## 7. 导师每周清单 & 首月里程碑

**导师每周固定动作**

- [ ] 周一分享前：确认本周阅读材料与反例（从 `ENGINEERING-STANDARDS.md` 4.5 节取）
- [ ] 周中：看一遍所有在途 PR，给轮值主审 1 次示范 Review
- [ ] 周五：主持/旁听 Review 例会，选 1 个最佳 PR 公开表扬
- [ ] 周五：给每位学员 15 分钟 1v1 反馈（只谈 1–2 个改进点）
- [ ] 周末：把本周重复出现 ≥3 次的问题写进规范或提成 lint 规则

**首月里程碑**

| 时间 | 里程碑 | 可验证结果 |
|---|---|---|
| 第 1 周末 | 分支保护 + PR 模板 + 三端 lint 配置合入 | 新 PR 自动带模板；lint 能跑 |
| 第 2 周末 | Agent 裸 except 清零 + 统一日志 | grep 无静默吞异常；pytest 绿 |
| 第 3 周末 | `InternalController` 拆分合入 | 行数减半，单测通过 |
| 第 4 周末 | 连接池 + 首批 8 个测试用例 + 第一次月度复盘 | 覆盖率有数字，复盘纪要 1 份 |
