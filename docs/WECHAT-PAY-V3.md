# 微信支付 V3 接入与切换指南

本文档说明商城支付从 **Mock 支付** 切换到 **微信支付 V3（Native 扫码）** 需要准备什么、改哪里、怎么验证。
相关设计见 [MALL-DESIGN.md](MALL-DESIGN.md) 第 9 节。

## 1. 现状

| 项 | 说明 |
|---|---|
| 默认模式 | `MALL_PAY_MOCK_ENABLED=true`、`WECHAT_PAY_ENABLED=false`：只走 Mock 支付，**不会初始化微信 SDK、不会访问微信服务器** |
| 已实现能力 | Native 预下单（`codeUrl`）、支付回调验签解密、主动查单、退款、回调原文落库 |
| 依赖 | `com.github.wechatpay-apiv3:wechatpay-java:0.2.17`（`backend-spring/pom.xml`） |
| 核心类 | `com.fitness.mall.pay.WechatPayV3Provider`、`PaymentService`、`PaymentSuccessHandler`、`MallPayController` |
| 回调地址 | `POST /api/v1/mall/pay/wechat/notify`（`SecurityConfig` 已放行，安全由验签保证） |
| 幂等 | Mock 支付 / 微信回调 / 主动查单三路统一走 `PaymentSuccessHandler.handleSuccess`（支付单 CAS + 订单 CAS） |

支付链路：

```
下单(WAIT_PAY) → POST /api/v1/mall/orders/{orderNo}/pay {"channel":"WECHAT"}
  → PaymentService.prepay → WechatPayV3Provider.prepay(NativePayService.prepay) → 返回 codeUrl
  → 用户扫码支付 → 微信回调 POST /api/v1/mall/pay/wechat/notify
      → MallPayController → PaymentService.handleWechatNotify
          → 记录 mall_pay_notify_log(raw_body)
          → WechatPayV3Provider.parseNotify（NotificationParser 验签 + AES-GCM 解密）
          → 校验支付单存在 + 回调金额 == 支付单金额（分）
          → PaymentSuccessHandler.handleSuccess（幂等）
              → 支付单 SUCCESS / 订单 PAID / 虚拟子单发放权益 / 实物子单 WAIT_SHIP
          → 返回 200 {"code":"SUCCESS","message":"成功"}；失败返回 500 {"code":"FAIL"}
  → 回调丢失兜底：POST /api/v1/mall/payments/{payNo}/sync（主动查单 queryOrderByOutTradeNo）
```

## 2. 需要准备的商户资料

| 资料 | 环境变量 | 说明 |
|---|---|---|
| 商户号 | `WECHAT_PAY_MCH_ID` | 微信支付商户平台 → 账户中心 |
| AppID | `WECHAT_PAY_APP_ID` | 与商户号绑定的公众号 / 小程序 / 开放平台应用 AppID |
| APIv3 密钥 | `WECHAT_PAY_API_V3_KEY` | 32 位，商户平台 → 账户中心 → API 安全 设置 |
| 商户证书序列号 | `WECHAT_PAY_MERCHANT_SERIAL_NO` | 商户平台 → API 安全 → 商户 API 证书 查看 |
| 商户私钥文件 | `WECHAT_PAY_PRIVATE_KEY_PATH` | `apiclient_key.pem` 在**容器内**的路径，如 `/app/secrets/apiclient_key.pem` |
| 回调地址 | `WECHAT_PAY_NOTIFY_URL` | 必须公网 **HTTPS** 可达、不带查询参数，如 `https://pay.example.com/api/v1/mall/pay/wechat/notify` |
| 开关 | `WECHAT_PAY_ENABLED=true` | 打开后才会初始化 SDK；`MALL_PAY_MOCK_ENABLED` 可按需保留或设 `false` 关闭 Mock |

> 微信支付 V3 **没有官方沙箱**。没有真实商户号时不要打开 `WECHAT_PAY_ENABLED`，继续使用 Mock 支付即可；拿到资料后按第 3 节切换。

## 3. 切换步骤

### 3.1 挂载私钥（不进 git）

```yaml
# docker-compose.yml -> backend.volumes 追加（示例）
    volumes:
      - ./secrets/wechat/apiclient_key.pem:/app/secrets/apiclient_key.pem:ro
```

把 `secrets/` 加入 `.gitignore`，私钥只读挂载，不要写进镜像或仓库。

### 3.2 注入环境变量

```bash
# .env 或命令行（不要提交到仓库）
WECHAT_PAY_ENABLED=true
MALL_PAY_MOCK_ENABLED=false
WECHAT_PAY_APP_ID=wx1234567890abcdef
WECHAT_PAY_MCH_ID=1900000001
WECHAT_PAY_API_V3_KEY=<32 位 APIv3 密钥>
WECHAT_PAY_MERCHANT_SERIAL_NO=<商户证书序列号>
WECHAT_PAY_PRIVATE_KEY_PATH=/app/secrets/apiclient_key.pem
WECHAT_PAY_NOTIFY_URL=https://pay.example.com/api/v1/mall/pay/wechat/notify
```

`docker-compose.yml` 的 `backend.environment` 已把这些变量透传到容器，执行 `docker compose up -d backend` 重建即可生效。

### 3.3 平台证书与网络

- SDK 使用 `RSAAutoCertificateConfig` 自动下载并缓存微信平台证书（用于回调验签），**后端容器需要能出网访问 `https://api.mch.weixin.qq.com`**；平台证书会定期更新，SDK 自动刷新。
- 回调要求微信服务器能访问 `WECHAT_PAY_NOTIFY_URL`（HTTPS 80/443）。本地开发通常没有公网入口：
  - 方案 A：内网穿透（frp / cpolar / ngrok 等）把公网 HTTPS 转发到 `localhost:8080`；
  - 方案 B：不配回调，支付后前端/用户调用 `POST /api/v1/mall/payments/{payNo}/sync` 主动查单（`WechatPayV3Provider.queryPaidTransactionId`），效果等价，只是到账状态有延迟。

## 4. 验证清单

1. **预下单**：`POST /api/v1/mall/orders/{orderNo}/pay {"channel":"WECHAT"}` 返回 `mock=false` 与 `codeUrl`（`weixin://wxpay/bizpayurl?...`），订单 `pay_channel=WECHAT`，`mall_payment` 新增 `WAIT_PAY` 记录。
2. **扫码支付**：用微信扫 `codeUrl` 支付，等待回调。
3. **回调审计**：`mall_pay_notify_log` 最新记录 `signature_valid=1`、`processed=1`、`pay_no/order_no` 正确；订单变为 `PAID`，虚拟子单发放权益（`mall_entitlement`），实物子单 `WAIT_SHIP`。
4. **幂等**：微信会重复通知，重复回调应返回 200 且不重复发放权益（`mall_entitlement` 唯一键 + `PaymentSuccessHandler` CAS）。
5. **金额校验**：篡改回调金额（需能构造合法签名，仅测试环境）应被拒绝并返回 500，`mall_pay_notify_log.error_msg` 记录「回调金额与支付单不一致」。
6. **超时关单**：未支付订单到达 `expire_time` 后被关闭（5 分钟秒杀单 / 30 分钟普通单），`prepay` 传入的 `time_expire` 与之一致。
7. **退款**：用户申请 → 管理端审核通过 → `RefundService` 调 `WechatPayV3Provider.refund`（`out_refund_no=refundNo`），`mall_refund.status=SUCCESS` 且写入 `channel_refund_id`；库存/权益按规则回滚。
8. **查单兜底**：回调未到达时调用 `/payments/{payNo}/sync`，`trade_state=SUCCESS` 时订单应变为 `PAID`。

## 5. 常见问题

| 现象 | 排查 |
|---|---|
| 下单返回 400「微信支付未配置」 | `WECHAT_PAY_ENABLED` 不为 `true` 或任一 `WECHAT_PAY_*` 为空；`WechatPayV3Provider.ensureInit` 会逐个校验 |
| 500「微信支付初始化失败」 | 私钥路径在容器内不存在/无读权限、私钥与证书序列号不匹配、容器无法访问 `api.mch.weixin.qq.com`（平台证书下载失败） |
| 回调返回 500「回调验签失败」 | 请求头 `Wechatpay-Serial/Nonce/Signature/Timestamp` 缺失或被网关改写；平台证书未下载成功；服务器时间偏差过大（>5 分钟） |
| 回调 200 但订单未变 PAID | 查看 `mall_pay_notify_log` 的 `error_msg`：支付单不存在 / 金额不一致 / 已关闭；`pay_no` 即 `out_trade_no` |
| 支付成功后订单仍显示待支付 | 回调丢失：调用 `/payments/{payNo}/sync` 主动查单；检查回调 URL 是否公网可达、是否被代理拦截 POST |
| 退款失败「微信退款请求失败」 | 退款金额超过可退金额、商户余额不足、原支付单不是微信渠道；查看后端日志 `wechat refund failed refundNo=...` |

## 6. 安全注意事项

- 私钥、APIv3 密钥只通过环境变量/只读挂载注入，**不入库、不进 git、不打日志**。
- 回调接口不依赖登录态，全部安全性来自验签 + 金额校验 + 幂等；`mall_pay_notify_log` 保留原始报文便于审计。
- 金额一律以「分」与微信交互（`toFen`），订单/支付单金额以服务端为准，不接受前端传金额。
- 生产环境务必关闭 `MALL_PAY_MOCK_ENABLED`，避免用户用 Mock 支付白嫖订单。
