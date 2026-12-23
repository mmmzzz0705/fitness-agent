# 团队工程规范与代码质量把控手册

> 适用仓库：fitness-agent（Spring Boot 3.3 + FastAPI/LangGraph + Vue 3）
> 基线时间：2026-12-23 · 基于 commit `245ceac`
> 配套文档：《TEAM-UPGRADE-PLAN.md》（8 周带教计划）、`SECURITY-AUDIT.md`、`REVIEW-v2.md`

---

## 0. 怎么用这份文档

| 角色/场景 | 先看哪几节 |
|---|---|
| 新人第一周 | 第 1 节（现状）、第 3 节（三端红线）、第 4.4 节（提 PR 前自检） |
| 写代码前 | 第 3 节对应端的红线与反例 |
| 提 PR 前 | 第 4.1 / 4.4 节 + `.github/pull_request_template.md` |
| 做 Code Review | 第 4.2–4.5 节（分级、清单、真实反例） |
| 迭代规划 | 第 7 节（30 天改进路线） |
| 技术负责人 | 第 2 节（三道防线）、第 4.7 节（度量） |

原则：**规范只写能落地的条目**。每条红线要么能靠工具检查，要么能靠 Review 清单检查；做不到的就不写。

---

## 1. 质量基线体检（实测，不是感觉）

### 1.1 规模与测试

| 端 | 代码规模 | 自动化测试 | Lint / 静态检查 |
|---|---|---|---|
| 后端 Spring | 主代码 78 个 Java 文件，约 3900 行（含测试） | 2 个测试类、5 个 `@Test` | 无（无 checkstyle / spotbugs / jacoco） |
| Agent Python | 应用 9 个文件约 1500 行 | 3 个测试文件、14 个用例 | 无（无 ruff / mypy / pyproject） |
| 前端 Vue | 19 个 SFC + 工具，共约 4500 行 | **0** | 无（无 eslint / prettier / vitest） |
| CI | `.github/workflows/ci.yml` 三个 job | 只跑 `mvn test` / `pytest` / `vite build` | 无覆盖率、无 lint、无依赖漏洞扫描 |

### 1.2 代码质量信号（可复查）

| 信号 | 实测 | 位置示例 |
|---|---|---|
| Python 裸 `except Exception` | 25 处，其中约 16 处 `pass` / `return` / 只 `print` 吞掉 | `agent-python/app/memory.py:53,97,127,133,173,184,191,198` |
| Python 日志 | 0 处 `logging`；错误靠 `print` / `traceback.print_exc()` | `agent-python/app/main.py:212`、`memory.py:200` |
| 重复实现 | `_text_of()` 在 main 与 agent 各写一份 | `main.py:47`、`agent.py:135` |
| 常量位置随意 | 常量定义在函数体内 | `main.py:148` `MAX_HISTORY_MESSAGES` |
| DB 连接 | 每条 SQL 新建一次 MySQL 连接，无池化 | `agent-python/app/db.py:10`，全文 11 处 `_conn()` |
| Java 弱类型契约 | `Map<String, Object>` 出现 **50 处**（多为统计/内部接口返回） | `WorkoutService.java:119`、`InternalController.java:95` |
| 魔法字符串 | 训练/计划状态用字面量散落多处 | `WorkoutService.java:61,113,179`（`"IN_PROGRESS"` / `"FINISHED"`） |
| 胖控制器 | `InternalController` 274 行、注入 7 个依赖、直接拼装返回结构 | `InternalController.java:72+` |
| 上帝组件 | `Coach.vue` 660 行、`WorkoutDetail.vue` 482 行、`app.css` 853 行 | `frontend-vue/src/views/` |
| 交互不一致 | 仍有 5 处原生 `confirm()` | `frontend-vue/src/views/` |
| 协作流程 | 无 PR 模板、无 CODEOWNERS、无 Review 分级与 SLA | `.github/` |

### 1.3 做得对、要守住的

- 构造器注入、Controller 不直接碰 Mapper、按 id 的访问有 `requireOwned/requireSession` 归属校验。
- Python 同步 IO 已用 `asyncio.to_thread` 包裹，避免阻塞事件循环。
- Agent 有工具调用上限 `MAX_TOOL_CALLS=12`、步数上限 `MAX_STEPS=8`、返回结果裁剪。
- 安全已完成一轮加固（见 `SECURITY-AUDIT.md`），但**没有回归测试固化**。

### 1.4 一句话结论

> 团队交付速度快、功能完整度高，但质量主要靠"作者自觉 + 手工回归"。
> 最大风险不是代码写得丑，而是**没有自动化防线**：三端无 lint、前端无测试、异常被静默吞掉、关键安全修复无测试保护。
> 改进顺序：**先把防线建起来（lint + CI 门禁 + PR 模板），再用真实代码做带教素材练人。**

---

## 2. 质量把控的三道防线

| 防线 | 负责人 | 具体动作 | 成本 | 失败后果 |
|---|---|---|---|---|
| ① 本地自检 | 作者 | 规范 + 自检清单 + 本地跑对应端测试 | 每次提交 5–15 分钟 | 打回重改，浪费 Reviewer 时间 |
| ② PR 评审 | Reviewer（轮值） | 分级评论（P0/P1/P2）+ 清单核对 | 每个 PR 15–30 分钟 | 问题进入主干，修复成本 ×10 |
| ③ CI 门禁 | 流水线 | lint + test + coverage + build + 依赖扫描 | 一次性建设 | 红灯 PR 禁止合入 |

### 2.1 分支保护与合入规则（建议立即配置）

1. 所有改动走 PR，禁止直接 push `main`（管理员也不例外，紧急情况事后补 PR 说明）。
2. 必需检查：`backend`、`agent`、`frontend`，接入 lint 后追加 `lint`。
3. 至少 1 名 Reviewer approve；涉及**安全 / 数据库结构 / Agent prompt 与工具**的改动需 2 名。
4. CI 红灯禁止合入，禁止 `--no-verify`，禁止 force push 到 `main`。
5. PR 有效改动 ≤ 400 行（自动生成的锁文件、SQL 种子、纯移动除外）；超了拆 PR。
6. 一个 PR 只做一件事：功能、重构、格式化不要混在同一个 PR 里。
7. 合入方式统一 Squash merge，标题遵循 Conventional Commits（`feat(scope): ...` / `fix(scope): ...`）。

### 2.2 CI 门禁演进（可直接照抄的配置）

**Python（`agent-python/ruff.toml`）**

```toml
line-length = 120
target-version = "py311"

[lint]
select = ["E", "F", "W", "I", "B", "UP", "S"]
ignore = ["S101", "S105", "S106", "E501"]  # 测试断言 / 配置里的 token 常量 / 长行交给格式化

[lint.per-file-ignores]
"tests/*" = ["S101", "B011"]
```

**前端（`frontend-vue/eslint.config.js`，flat config）**

```js
import js from '@eslint/js'
import pluginVue from 'eslint-plugin-vue'

export default [
  js.configs.recommended,
  ...pluginVue.configs['flat/recommended'],
  {
    rules: {
      'no-unused-vars': ['warn', { argsIgnorePattern: '^_' }],
      'vue/multi-word-component-names': 'off',
      'vue/max-attributes-per-line': 'off',
    },
  },
]
```

**CI 追加步骤（`ci.yml`）**

```yaml
  agent:
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-python@v5
        with: { python-version: '3.12' }
      - name: Install deps
        working-directory: agent-python
        run: |
          pip install -r requirements.txt
          pip install ruff pytest-cov
      - name: Lint
        working-directory: agent-python
        run: ruff check app tests
      - name: Test with coverage
        working-directory: agent-python
        run: pytest tests -q --cov=app --cov-report=term-missing --cov-fail-under=45

  frontend:
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-node@v4
        with: { node-version: '22', cache: npm, cache-dependency-path: frontend-vue/package-lock.json }
      - name: Install & Lint & Test & Build
        working-directory: frontend-vue
        run: |
          npm ci
          npm run lint
          npm run test -- --run
          npm run build

  backend:
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: '21', cache: maven }
      - name: Test with coverage
        working-directory: backend-spring
        run: mvn -B test jacoco:report
```

> 落地节奏：**先"告警"后"阻断"**。存量代码一次性接入 lint 必然几百条告警，先只对改动文件/新增文件报错（`ruff check --diff`、`eslint --no-warn-ignored` 配合 `lint-staged`），一周后再把阈值提为全量阻断。

---

## 3. 三端编码规范

### 3.1 通用红线（所有语言，Review 直接打 P0/P1）

1. **禁止吞异常**：不允许空 catch / `except Exception: pass`；要么处理，要么带上上下文再抛，要么记日志并显式降级。
2. **禁止魔法值**：状态、类型、阈值用枚举或具名常量；同一字符串出现 ≥2 处必须提取。
3. **单一职责**：一个函数只做一件事，超过 50 行先想能不能拆；一个类/组件超过 300 行必须拆。
4. **命名说人话**：变量名体现业务含义，不写 `data1`、`tmp`、`flag`；布尔值用 `is/has/can` 开头。
5. **不留垃圾**：不提交注释掉的代码、调试 `print`/`console.log`、`TODO` 必须带负责人和期限（`// TODO(zhang, 2027-01-15): ...`）。
6. **改逻辑必须带测试**；纯样式/文档改动可豁免，但要在 PR 里写明。
7. **安全默认开启**：所有按 id 访问的数据必须校验归属；所有外部输入必须校验长度/范围/枚举。
8. **不重复造轮子**：同一工具函数只允许一个实现（反例见 4.5）。

### 3.2 Java / Spring Boot

**分层职责**

| 层 | 该做 | 不该做 |
|---|---|---|
| Controller | 参数绑定与 `@Valid`、调用 Service、包装 `Result` | 写业务判断、拼装复杂结构、直接调 Mapper |
| Service | 业务规则、事务边界、归属校验、编排 | 感知 `HttpServletRequest`、返回 `Result` |
| Mapper | 数据访问（SQL / 条件构造） | 业务分支判断 |
| DTO | `record` + Bean Validation 注解 | 直接拿 Entity 当写请求体 |

**红线**

- 状态用枚举，不用字符串字面量：反例 `WorkoutService.java:61,113,179` 的 `"IN_PROGRESS"` / `"FINISHED"`。
- 跨层返回类型化 VO，不返回 `Map<String, Object>`（当前 50 处，优先改新增接口；存量在改动时顺手收敛）。
- 多表写操作必须 `@Transactional`；只读查询不加事务。注意 `PlanService.delete/update` 这种"删子表再写"的操作必须在一个事务内（现状正确，保持）。
- 按 id 的入口先做归属校验：`requireOwned` / `requireSession` 模式（现状正确，保持并复用）。
- 业务失败抛 `BusinessException(code, msg)`；未知异常交给 `GlobalExceptionHandler` 记日志（现状正确）。
- 日志用 SLF4J 占位符：`log.warn("business error code={} msg={}", e.getCode(), e.getMessage())`，禁止字符串拼接与 `System.out`。
- 分页上限统一收口（现状 `Math.min(size, 100)`，保持）。
- Controller 超过 200 行或依赖超过 5 个 → 拆分。`InternalController`（274 行 / 7 依赖）应拆为薄 Controller + `InternalQueryService`（查询/聚合）+ 复用既有 `*Service`（写操作）。

**反例 → 正例（状态枚举）**

```java
// Before: WorkoutService.java:61 / 113 / 179
s.setStatus("IN_PROGRESS");

// After: com/fitness/workout/WorkoutStatus.java
public enum WorkoutStatus { IN_PROGRESS, FINISHED }
s.setStatus(WorkoutStatus.IN_PROGRESS.name());
```

### 3.3 Python / Agent 服务

**模块边界**

| 模块 | 职责 | 禁止 |
|---|---|---|
| `main.py` | HTTP / SSE 协议、内部 token 校验、入参校验、持久化编排 | 写 prompt、直接拼 SQL |
| `agent.py` | 意图路由、ReAct 循环、prompt 组装、artifacts 提取 | 直接访问 DB / 发 HTTP |
| `tools.py` | 工具定义、参数规整、结果裁剪 | 跨请求共享可变全局状态 |
| `memory.py` | 画像格式化、事实/语义记忆读写 | 在事件循环里做同步 IO |
| `db.py` | Agent 自有表（`agent_*`、`llm_call_log`）SQL | 碰业务表（业务数据一律走 `spring_client`） |
| `rag.py` | 向量检索与记忆存取 | 业务判断 |
| `spring_client.py` / `config.py` | 内部 HTTP 客户端 / 配置 | 散落的环境变量读取 |

**红线**

- 禁止 `except Exception: pass`。按两类处理：**可降级**（记忆抽取、语义检索失败）→ `logger.warning(..., exc_info=True)` 后继续；**不可降级**（DB 写会话失败、路由关键路径）→ 上抛或返回明确错误。反例：`memory.py:53,97,127,133,173,184,191,198`。
- 统一 `logging`（`logging.getLogger(__name__)`），禁止 `print` 与 `traceback.print_exc()`（`main.py:212`）。日志必须带 `user_id` / `conversation_id` 等定位字段。
- 同步 IO（pymysql、httpx）必须 `asyncio.to_thread`（现状正确，保持）。
- 公共函数只保留一份：`main.py:47` 与 `agent.py:135` 的 `_text_of` 合并到 `utils.py` 或从 agent 导入。
- 常量放模块顶部：`main.py:148` 的 `MAX_HISTORY_MESSAGES` 上提。
- 所有对外函数写类型标注；请求体用 Pydantic `Field` 限制长度/范围（现状 `ChatRequest` 做得对）。
- 工具必须：参数容错、结果紧凑（≤ `SEARCH_MAX_LEN`）、有总调用上限（`MAX_TOOL_CALLS`）、**幂等或可重放**（重复调用不产生重复数据）。
- Prompt 视为代码：改动要说明动机，并跑评测用例（见《TEAM-UPGRADE-PLAN.md》第 8 周）。
- DB 访问：`db.py:10` 每条 SQL 新建连接，应改为连接池或复用连接封装（至少 `pymysql` + 连接复用/`DBUtils.PooledDB`）。

### 3.4 Vue 3 前端

- 视图只做编排；所有请求走 `src/api/*`，统一经 `src/api/http.js`（现状正确，保持）。
- 单文件组件 > 300 行必须拆：`Coach.vue`（660 行）抽 `useChatStream` / `useMemories` composable；`WorkoutDetail.vue`（482 行）抽 `ExerciseSwapDialog.vue`。
- 禁止原生 `alert` / `confirm`（当前 5 处 `confirm`），统一用 `utils/toast.js` 或统一 Modal 组件。
- `v-html` 只允许出现在 `MarkdownBody.vue`（经 DOMPurify）；新增任何 `v-html` 都是 P0。
- 每个异步视图三态齐全：loading / empty / error；错误提示不裸露后端异常原文。
- 样式复用 `styles/app.css` 的变量与类，不散落硬编码色值；`app.css`（853 行）按「基础变量 / 布局 / 组件 / 页面」拆文件。
- 命名：组件 PascalCase，composable `useXxx`，事件 `kebab-case`。

---

## 4. 代码评审（Code Review）制度

### 4.1 PR 规则

| 项 | 规则 |
|---|---|
| 粒度 | 一个 PR 一件事；有效 diff ≤ 400 行 |
| 描述 | 必须填 `.github/pull_request_template.md`：变更说明、影响面、验证记录 |
| 自检 | 作者先过 4.4 清单，再 @Reviewer |
| 响应 | Reviewer 24 小时内给首轮意见（超过请作者在群里催） |
| 合入 | 所有 P0 解决 + P1 解决或开 issue 跟踪 + CI 绿 + 至少 1 approve |

### 4.2 评审流程

1. 作者提 PR 并填写模板，附验证命令/截图。
2. 轮值主审分配 Reviewer（跨模块改动找对应模块 owner）。
3. Reviewer 按 4.3 分级评论，每条意见写清**问题 + 原因 + 建议改法**。
4. 作者逐条回复（接受并改 / 说明不改的理由），改完请求复审。
5. Approve 后 Squash merge；周五 Review 例会挑 1 个 PR 做公开复盘。

### 4.3 评论分级（统一前缀，避免"感觉不对"式讨论）

| 级别 | 含义 | 处理 |
|---|---|---|
| **P0 阻断** | 正确性 bug、安全/越权、数据不一致、崩溃、吞异常导致静默失败 | 必须修复后才能合入 |
| **P1 应改** | 可维护性明显受损、边界条件遗漏、缺测试、性能隐患、重复实现 | 合入前修复，或开 issue 并注明 |
| **P2 建议** | 命名、风格、可选优化、个人偏好 | 作者自行决定，不阻塞 |
| **Q 提问** | 没看懂，请作者解释 | 作者回复即可 |

要求：**P0/P1 必须写"为什么"**（会出什么故障 / 违反哪条规范）；禁止"改一下"、"优化下"这类无信息量评论。

### 4.4 作者自检清单（提 PR 前逐项打勾）

通用：
- [ ] 改动聚焦单一目标，有效 diff ≤ 400 行
- [ ] 本地跑过对应端测试/构建（`mvn test` / `pytest` / `npm run build`）
- [ ] 新增/修改逻辑有测试，或说明了不需要的理由
- [ ] 无裸 except、调试输出、注释掉的代码、无主 TODO
- [ ] 按 id 访问的数据已校验归属；新增入参已校验
- [ ] 数据库变更走 Flyway 新脚本，未改已执行脚本
- [ ] 接口/配置/环境变量变化已同步 README 或文档

Java：
- [ ] 状态/类型没有新增字符串字面量
- [ ] 多表写操作在 `@Transactional` 内
- [ ] 新增接口返回类型化 VO 而非 `Map<String, Object>`
- [ ] 日志用占位符且带关键 id

Python：
- [ ] 异常处理有日志或显式上抛，无静默吞掉
- [ ] 同步 IO 已 `asyncio.to_thread`
- [ ] 工具调用有上限/结果有裁剪/幂等
- [ ] prompt 改动跑了评测用例

Vue：
- [ ] 无原生 alert/confirm；`v-html` 仅经 `MarkdownBody`
- [ ] loading / empty / error 三态齐全
- [ ] 组件/文件未超过 300 行（超了说明原因）

### 4.5 真实反例 → 改法（带教素材，直接拿去讲）

| # | 位置 | 问题 | 为什么是问题 | 改法 |
|---|---|---|---|---|
| 1 | `memory.py:53,97,127...` | 裸 `except Exception: pass/return` | 记忆抽取失败时用户毫无感知，画像/事实静默丢失，排查无日志 | 分类处理：可降级记 `logger.warning(..., exc_info=True)`，关键路径上抛 |
| 2 | `main.py:47` vs `agent.py:135` | `_text_of` 重复实现 | 两处逻辑漂移后流式输出与落库文本不一致 | 抽到公共模块，只留一份 |
| 3 | `db.py:10` 全文 11 处 `_conn()` | 每条 SQL 新建连接 | 连接开销大、无池化，并发下易打满 MySQL 连接数 | 连接池（`DBUtils.PooledDB`）或统一连接管理 |
| 4 | `WorkoutService.java:61,113,179` | `"IN_PROGRESS"` / `"FINISHED"` 魔法字符串 | 拼错不报错、改状态漏改一处就出脏数据 | 枚举 `WorkoutStatus`，DB 仍存字符串 |
| 5 | `InternalController.java`（274 行 / 7 依赖） | 胖控制器：协议层里做查询拼装 | 难测、难复用，Agent 接口与面向前端接口逻辑各写一遍 | 拆 `InternalQueryService`，Controller 只做参数与 `Result` 包装 |
| 6 | `WorkoutService.java:119` | 返回 `List<Map<String, Object>>` | 字段名靠约定，改名无编译期保护，前端/Agent 契约漂移 | 定义 `LastSetVO` record |
| 7 | `Coach.vue` 660 行 / `WorkoutDetail.vue` 482 行 | 上帝组件：SSE、会话、记忆、渲染、弹窗全在一个文件 | 无法单测、改一处怕碰坏另一处、多人改必冲突 | 抽 composable 与子组件，目标 < 300 行 |
| 8 | 前端 5 处 `confirm()` | 原生弹窗与全站视觉/交互不一致 | 不可定制、移动端体验差、无法统一埋点 | 统一 Modal / toast |

> 带教用法：每周五 Review 例会拿 1 条做 15 分钟复盘——先让学员自己找问题，再对照上表。

### 4.6 评审尺度校准（每周五 15 分钟）

1. 匿名展示 1 个本周真实 PR（隐去作者）。
2. 每人独立写 3 条评论（标 P0/P1/P2）。
3. 对比导师版评论，讨论差异：漏掉了哪类问题？级别定高了还是低了？
4. 沉淀"本周评审共识"1 条，补进本手册。

常见偏差：只挑命名格式不抓正确性；评论不给理由；不敢提 P0；把个人偏好当规范；一次提 20 条把作者淹没（应聚焦 1–2 个关键点 + 其余标 P2）。

### 4.7 度量（月度看板，只看趋势，不做个人排名）

| 指标 | 定义 | 基线（2026-12） | 3 个月目标 |
|---|---|---|---|
| PR 平均有效改动行数 | 排除锁文件/种子/纯移动 | 待统计 | ≤ 400 |
| 首轮 Review 响应时长 | 提 PR → 首条评论 | 无统计 | < 24h |
| 新增代码测试覆盖率 | JaCoCo / pytest-cov / Vitest | 未接入 | ≥ 60% |
| 缺陷逃逸数 | 合入后被发现需修复的缺陷/月 | 待统计 | 环比下降 |
| P0 级 Review 问题数/PR | 按 4.3 分级统计 | 待统计 | 下降 |
| Agent 评测通过率 | 第 8 周建立的评测集 | 未建立 | ≥ 85% |

---

## 5. 测试策略

### 5.1 测试金字塔在本项目的分配

| 层 | 后端 Spring | Agent Python | 前端 Vue |
|---|---|---|---|
| 单元测试（主） | Service + Mockito（现状模式正确） | 纯函数：路由解析、`_compact_exercises`、`format_profile`、`_redundant`、`_is_protocol_error` | 工具函数、composable、`MarkdownBody` 消毒 |
| 切片/集成（辅） | Controller `@WebMvcTest` + 校验/鉴权 | FastAPI `TestClient` + mock LLM/HTTP | 关键表单组件（可选） |
| 端到端（少） | 冒烟：登录 → 记录训练 → 统计 | 1 条真实 LLM 冒烟（nightly，不阻塞 PR） | 构建通过 + 关键页手工清单 |

### 5.2 现在就该补的测试（真实缺口，直接当任务派）

1. `PlanService.saveDays`：不存在的动作 id → 400；引用他人自定义动作 → 403；空 days；`dayIndex` 缺省递增；排序号递增。
2. `WorkoutService.addSet`：已结束训练 → 400；他人 session → 403；他人自定义动作 → 403；`setIndex` 递增；热身组不计入容量（已有）。
3. `WorkoutService.createFromPlan`：计划不属于当前用户 → 403；day 不属于该 plan → 404。
4. `memory.extract_and_store`：LLM 返回非 JSON / Markdown 代码块包裹 / 字段缺失 / 超长文本时不崩溃；`remove_fact_ids` 越权 id 被忽略。
5. `tools`：多词搜索、部位别名、空结果提示；`log_diet` 参数校验；工具结果裁剪长度。
6. 前端：`MarkdownBody` 对 `<script>` / `onerror` 的消毒断言；`toast` 单例行为。
7. 安全回归：越权访问他人计划/训练/自定义动作 → 403；内部接口无 token → 401；登录连续失败触发锁定。

### 5.3 好测试的标准

- **快**：单测毫秒级，不连真实 DB/LLM（用 mock 或内存替身）。
- **稳**：不依赖当前时间/顺序/网络；时间用注入或固定值。
- **独立**：一个用例只验证一件事，失败信息直接能定位。
- **测行为不测实现**：断言返回值/副作用，不断言内部私有方法调用次数。
- **命名**：`should_xxx_when_yyy` 或中文场景名，如 `finishComputesVolumeExcludingWarmup`。
- **覆盖率**：存量不强制，**改到哪补到哪**（童子军规则）；新增代码 ≥ 60%，核心 Service ≥ 80%。

---

## 6. 架构边界与依赖规则

```
前端 Vue ──/api/v1/*──▶ Spring Boot ──▶ MySQL / Redis
                          ▲
                          │ /internal/* (X-Internal-Token)
                          │
                     Python Agent ──▶ Qdrant（向量） / MySQL agent_* 表 / LLM
```

- **后端**：`Controller → Service → Mapper`，禁止反向与跨层；`internal` 包复用业务 Service，不绕过 Service 直连 Mapper（现状 `InternalController` 直接注入 `StatsMapper`/`ExerciseMapper`/`BodyMetricMapper`，拆分时一并收敛）。
- **Agent**：`main → agent → tools → (spring_client | db | rag)`；`db.py` 只碰 `agent_*` 与 `llm_call_log`，业务数据一律走 `spring_client` 的 `/internal` 接口。
- **前端**：`views → api/* → http.js`；禁止视图层直接拼 URL 或绕过 `http.js` 处理错误。
- **跨端契约**：后端 DTO/VO 字段是唯一事实来源；Agent 工具输出与前端消费字段以 DTO 为准，不各自约定。
- **允许的例外必须写进本文件**，口头约定不算。

---

## 7. 30 天改进路线

| 时间 | 事项 | 验收标准 |
|---|---|---|
| 本周 | 配置分支保护（必需检查 + 1 approve）；启用 PR 模板；三端各选 1 人跑通 lint 配置并提 PR | 新 PR 自动带模板；lint 配置合入 |
| 本周 | 修复 1 个真实 P0 级问题并配测试（如 `memory.py` 裸 except → logging） | PR 合入 + 测试通过 |
| 两周内 | CI 增加 lint + coverage；前端接入 Vitest；补 5.2 中前 4 类测试 | CI 绿灯且覆盖率有数字 |
| 两周内 | 拆 `InternalController`、抽 `Coach.vue` 的 SSE/记忆逻辑 | 对应文件行数减半，无行为回归 |
| 本月 | 状态枚举替换、`db.py` 连接池、`_text_of` 去重、`MAX_HISTORY_MESSAGES` 上提 | 按 4.5 反例表逐项关闭 |
| 本月 | 建立 Agent 评测集并接入脚本；首次月度质量复盘 | 评测可一键跑，输出报告 |

---

## 附录：检查命令速查

```bash
# 后端
cd backend-spring && mvn -B test

# Agent
cd agent-python && .venv/Scripts/python.exe -m pytest tests -q

# 前端
cd frontend-vue && npm run build

# 本次体检用到的快速扫描（Python 裸 except / print）
grep -rn "except Exception" agent-python/app
grep -rn "^\s*print(" agent-python/app
```
