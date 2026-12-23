# 安全审计与加固报告

> 审计时间：2026-12-23 · 范围：SpringBoot 后端 / Python Agent / Vue 前端 / Docker 与 Nginx 部署配置

## 1. 风险汇总

| 级别 | 问题 | 状态 |
|---|---|---|
| 高 | 登录锁定仅按用户名，攻击者可锁定任意账号（账号锁定 DoS） | ✅ 已修复 |
| 高 | 输入校验缺失：饮食/训练/指标/画像/计划/动作等 DTO 无范围与长度限制（可写脏数据、触发 500、BCrypt/大请求滥用） | ✅ 已修复 |
| 中 | 跨用户资源越权：读取他人自定义动作、引用他人自定义食物/动作到饮食/训练/计划 | ✅ 已修复 |
| 中 | 分页参数无上限（`size=100000` 可拖垮数据库） | ✅ 已修复 |
| 中 | Agent 对话无频率限制、消息长度无上限（刷 token 成本 DoS） | ✅ 已修复 |
| 中 | 中间件/后端/Agent 端口绑定 0.0.0.0（MySQL/Redis/Qdrant/Agent 暴露到局域网） | ✅ 已修复 |
| 中 | 缺少安全响应头与 CSP；登录页生产环境展示演示账号 | ✅ 已修复 |
| 中 | ECharts < 6.1.0 存在 XSS 公告（GHSA-fgmj-fm8m-jvvx），且图表 tooltip 默认 HTML 渲染 | ✅ 已升级至 6.1.0 + `renderMode: 'richText'` |
| 中 | 内部 token 比较非常量时间；JWT/internal token 默认弱密钥无告警；JWT 有效期 7 天偏长 | ✅ 已修复 |
| 低 | `deleteSemantic` 路径参数未校验 UUID，可能拼接到内部代理 URL | ✅ 已修复 |
| 低 | Agent 服务暴露 `/docs`、`/openapi.json`；异常参数返回 500 而非 400 | ✅ 已修复 |
| 低 | Markdown 渲染 DOMPurify 配置偏宽 | ✅ 已加固 |
| 低 | 未跟踪 `.env`、依赖审计 | ✅ 已确认（0 漏洞） |

## 2. 已实施加固

### 2.1 认证与防爆破
- `AuthService.login(req, clientIp)`：锁定/失败计数键改为 `IP + 用户名`，新增单 IP 5 分钟 30 次失败锁定；攻击者无法再通过他人用户名打满账号锁定。
- `AuthController` 从 `X-Real-IP`（Nginx 覆盖写入）取客户端 IP，无则回退 `remoteAddr`。
- `JwtUtil` / `InternalTokenFilter`：启动时检测默认/过短密钥并输出告警；内部 token 使用 `MessageDigest.isEqual` 常量时间比较。
- JWT 默认有效期由 168h 调整为 72h（可用 `JWT_EXPIRE_HOURS` 配置）。
- 登录/注册 DTO 增加长度限制（用户名 ≤50、密码 ≤100、昵称 ≤50）。

### 2.2 输入校验与分页限制
- `AddDietRequest`：餐次白名单、份数 0.01–1000、热量/宏量上限、食物名长度。
- `AddSetRequest` / `UpdateSetRequest`：次数 1–1000、重量 0–2000kg、RPE 0–10、热身 0/1、休息 0–3600s。
- `MetricRequest`：体重 20–500kg、体脂 1–80%（`MetricController` 补 `@Valid`）。
- `ProfileRequest`：字符串长度、身高/体重/频率/饮食目标范围（`ProfileController` 补 `@Valid`）。
- `ExerciseRequest`：字段长度、难度 1–5、图片/视频 URL 仅允许 http/https。
- `PlanRequest` / `PlanDayRequest` / `PlanExerciseRequest`：级联 `@Valid` + 字段范围。
- `FoodRequest`、`CreateWorkoutRequest`、`UpdateWorkoutRequest`：长度与数值范围。
- 动作库/食物/训练列表分页统一限制 `page ≥ 1`、`size ≤ 100`。
- `GlobalExceptionHandler` 增加 JSON 解析失败、类型不匹配、缺参、约束违反统一返回 400，避免 500 噪声。

### 2.3 越权访问修复
- `ExerciseService.get(userId, id)`：他人自定义动作返回 403；`ExerciseController.get` 传入当前用户。
- `DietService.add`：`foodId` 为他人自定义食物时返回 403。
- `WorkoutService.addSet`：引用他人自定义动作返回 403。
- `PlanService.saveDays`：计划中的动作必须存在且对当前用户可见。

### 2.4 Agent 接口
- `AgentController.chat`：消息非空且 ≤2000 字；`conversationId` 必须为数字；每用户每分钟最多 20 次对话（Redis，不可用时降级）。
- `AgentController.rename`：会话名 ≤100 字；`deleteSemantic`：UUID 正则校验。
- Python `main.py`：Pydantic `Field` 限制消息/会话名长度与 id 范围；`hmac.compare_digest` 校验内部 token；关闭 `/docs`、`/redoc`、`/openapi.json`；响应增加 `X-Content-Type-Options`、`X-Frame-Options`。
- `InternalController.quickLog`：限制动作数 ≤30、单动作组数 ≤30、总组数 ≤200、训练名 ≤100 字。

### 2.5 部署与前端
- `docker-compose.yml`：MySQL / Redis / Qdrant / backend / agent 端口全部绑定 `127.0.0.1`，仅前端 8088 对外；MySQL 密码支持 `MYSQL_ROOT_PASSWORD` 注入，healthcheck 不再硬编码密码。
- `nginx.conf`：`server_tokens off`；新增 CSP、X-Content-Type-Options、X-Frame-Options、Referrer-Policy、Permissions-Policy；反代补充 `X-Real-IP` / `X-Forwarded-For` / `X-Forwarded-Proto`。
- 登录页演示账号提示仅在开发模式或显式 `VITE_SHOW_DEMO=true` 时显示。
- `MarkdownBody.vue`：DOMPurify 禁止 `style/iframe/form` 等标签、`on*`/`style` 属性与 data 属性。
- `echarts` 升级至 `6.1.0`，所有图表 tooltip 使用 `renderMode: 'richText'`（canvas 文本，不走 HTML）。

## 3. 验证结果

- 后端 `mvn test` 通过；Python `pytest` 14 项通过；前端 `npm run build` 通过。
- `npm audit --omit=dev`：**0 vulnerabilities**。
- 响应头实测：CSP / X-Frame-Options / X-Content-Type-Options / Referrer-Policy / Permissions-Policy 均已下发；`Server: nginx` 无版本号。
- 端口实测：MySQL/Redis/Qdrant/backend/agent 仅监听 `127.0.0.1`，前端 `8088` 对外。
- 接口实测：
  - 非法餐次 / 负数份数 / 超长训练名 → 400；
  - `size=10000` → 自动收敛为 100；
  - 2001 字对话消息 → 400；非法 UUID 记忆删除 → 400；
  - 不存在用户名连续错密 5 次 → 429，期间正常用户 `demo` 登录仍成功（账号锁定 DoS 已消除）；
  - 未带 token 访问 `/internal/**` → 401；Agent `/docs` → 404。
- 浏览器验证统计页在 ECharts 6 + CSP 下正常渲染。

## 4. 残余风险与生产部署建议

1. **必须替换默认密钥**：`JWT_SECRET`（≥32 字节随机）、`INTERNAL_TOKEN`（≥32 字节随机）、`MYSQL_ROOT_PASSWORD`；启动日志已对默认值告警。
2. **HTTPS**：生产环境在 Nginx/网关终止 TLS，开启 HSTS，禁止明文 HTTP。
3. **Redis / MySQL 鉴权与最小权限**：当前 Redis 无密码（已仅监听本机）；生产建议开启 Redis `requirepass` 并创建仅限 `fitness` 库的 MySQL 业务账号，禁用 root 远程登录。
4. **Token 存储**：前端 JWT 存在 `localStorage`，已有 CSP + Markdown 清洗降低 XSS 面；更高安全等级建议改 HttpOnly + SameSite Cookie。
5. **Agent 提示词注入**：用户输入会进入 LLM 与记忆抽取，当前工具均受内部接口与用户归属校验约束，无法越权读写他人数据；建议后续对记忆写入做二次校验与人工可见/可删（已支持）。
6. **依赖与供应链**：建议在 CI 增加 `npm audit --omit=dev` 与 Python `pip-audit`；定期升级镜像。
7. **Swagger**：生产部署可设置 `SPRINGDOC_SWAGGER_UI_ENABLED=false` / `SPRINGDOC_API_DOCS_ENABLED=false` 关闭文档端点。
8. **日志与备份**：`llm_call_log.error_msg` 不记录密钥；建议生产接入集中日志与数据库定期备份。
