-- ============================================================================
-- V3: 健身商城（mall）表结构
-- 范围：商品/SKU、秒杀场次与活动库存、购物车、收货地址、订单（主单 + 子单）、
--       支付单、退款单、优惠券、虚拟权益、库存流水、本地消息表（outbox）、状态日志
-- 约定：金额 DECIMAL(10,2)；状态字段用 VARCHAR 存枚举名；时间 DATETIME
-- ============================================================================

-- 管理端角色：USER / ADMIN（独立 admin-vue 项目登录后按此校验）
ALTER TABLE `user`
  ADD COLUMN `role` VARCHAR(20) NOT NULL DEFAULT 'USER' COMMENT 'USER / ADMIN' AFTER `avatar_url`;

-- ---------------------------------------------------------------------------
-- 商品域
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mall_category (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  name        VARCHAR(50)  NOT NULL,
  icon        VARCHAR(100),
  sort_order  INT          NOT NULL DEFAULT 0,
  status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商城分类';

CREATE TABLE IF NOT EXISTS mall_product (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  category_id   BIGINT       NOT NULL,
  name          VARCHAR(120) NOT NULL,
  subtitle      VARCHAR(200),
  description   TEXT,
  cover_url     VARCHAR(500),
  images        JSON,
  product_type  VARCHAR(20)  NOT NULL COMMENT 'PHYSICAL 实物 / VIRTUAL 虚拟',
  virtual_type  VARCHAR(20)  NULL COMMENT 'MEMBERSHIP 会员 / COURSE 课程 / PLAN 训练计划',
  membership_days INT        NULL COMMENT '会员商品有效天数',
  status        TINYINT      NOT NULL DEFAULT 1 COMMENT '1 上架 0 下架',
  sales         INT          NOT NULL DEFAULT 0,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_product_category (category_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商城商品 SPU';

CREATE TABLE IF NOT EXISTS mall_sku (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  product_id     BIGINT        NOT NULL,
  name           VARCHAR(100)  NOT NULL COMMENT '规格名，如 香草味 1kg / 30 天',
  spec           JSON          NULL COMMENT '规格键值，如 {"口味":"香草","规格":"1kg"}',
  price          DECIMAL(10,2) NOT NULL,
  original_price DECIMAL(10,2) NULL,
  stock          INT           NOT NULL DEFAULT 0 COMMENT '可售库存（普通订单以此为准）',
  image_url      VARCHAR(500),
  status         TINYINT       NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用',
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_sku_product (product_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商城 SKU（库存/价格粒度）';

-- ---------------------------------------------------------------------------
-- 秒杀域：场次 + 活动商品（独立活动库存）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mall_seckill_session (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  name        VARCHAR(80) NOT NULL,
  start_time  DATETIME    NOT NULL,
  end_time    DATETIME    NOT NULL,
  status      TINYINT     NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用（进行中按时间判断）',
  created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_seckill_session_time (start_time, end_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀场次';

CREATE TABLE IF NOT EXISTS mall_seckill_item (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  session_id     BIGINT        NOT NULL,
  sku_id         BIGINT        NOT NULL,
  product_id     BIGINT        NOT NULL,
  seckill_price  DECIMAL(10,2) NOT NULL,
  stock          INT           NOT NULL COMMENT '活动总库存（独立于 SKU 库存）',
  sold           INT           NOT NULL DEFAULT 0 COMMENT 'DB 侧已售（异步累加，最终一致）',
  limit_per_user INT           NOT NULL DEFAULT 1 COMMENT '每人限购件数，1 即一人一单',
  sort_order     INT           NOT NULL DEFAULT 0,
  status         TINYINT       NOT NULL DEFAULT 1,
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_seckill_item_session_sku (session_id, sku_id),
  KEY idx_seckill_item_sku (sku_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀活动商品';

CREATE TABLE IF NOT EXISTS mall_seckill_record (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  session_id     BIGINT      NOT NULL,
  item_id        BIGINT      NOT NULL,
  user_id        BIGINT      NOT NULL,
  request_id     VARCHAR(40) NOT NULL,
  order_no       VARCHAR(32) NULL,
  quantity       INT         NOT NULL DEFAULT 1,
  status         VARCHAR(20) NOT NULL DEFAULT 'RESERVED' COMMENT 'RESERVED 已预扣 / CREATED 已生成订单 / CANCELLED 已取消',
  created_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_seckill_item_user (item_id, user_id),
  UNIQUE KEY uk_seckill_request (request_id),
  KEY idx_seckill_record_order (order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='秒杀预扣记录（DB 层一人一单兜底）';

-- ---------------------------------------------------------------------------
-- 购物车 / 地址
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mall_cart_item (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT   NOT NULL,
  sku_id      BIGINT   NOT NULL,
  quantity    INT      NOT NULL DEFAULT 1,
  checked     TINYINT  NOT NULL DEFAULT 1 COMMENT '1 勾选 0 未勾选',
  created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_cart_user_sku (user_id, sku_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='购物车';

CREATE TABLE IF NOT EXISTS mall_address (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT       NOT NULL,
  receiver    VARCHAR(50)  NOT NULL,
  phone       VARCHAR(20)  NOT NULL,
  province    VARCHAR(50)  NOT NULL,
  city        VARCHAR(50)  NOT NULL,
  district    VARCHAR(50)  NOT NULL,
  detail      VARCHAR(200) NOT NULL,
  is_default  TINYINT      NOT NULL DEFAULT 0,
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_address_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='收货地址';

-- ---------------------------------------------------------------------------
-- 订单域：主订单（支付维度）+ 子订单（履约维度）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mall_order (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_no        VARCHAR(32)  NOT NULL,
  user_id         BIGINT       NOT NULL,
  order_type      VARCHAR(20)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL / SECKILL',
  status          VARCHAR(20)  NOT NULL COMMENT 'WAIT_PAY / PAID / COMPLETED / CANCELLED / REFUNDED',
  goods_amount    DECIMAL(10,2) NOT NULL COMMENT '商品总额',
  freight_amount  DECIMAL(10,2) NOT NULL DEFAULT 0,
  discount_amount DECIMAL(10,2) NOT NULL DEFAULT 0,
  pay_amount      DECIMAL(10,2) NOT NULL COMMENT '实付 = 商品 - 优惠 + 运费',
  coupon_id       BIGINT       NULL COMMENT 'mall_coupon.id',
  pay_channel     VARCHAR(20)  NULL COMMENT 'MOCK / WECHAT',
  pay_time        DATETIME     NULL,
  expire_time     DATETIME     NOT NULL,
  cancel_time     DATETIME     NULL,
  cancel_reason   VARCHAR(100) NULL,
  address_snapshot JSON        NULL,
  remark          VARCHAR(200),
  version         INT          NOT NULL DEFAULT 0 COMMENT '乐观锁',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_order_no (order_no),
  KEY idx_order_user_status (user_id, status),
  KEY idx_order_status_expire (status, expire_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商城主订单（支付维度）';

CREATE TABLE IF NOT EXISTS mall_sub_order (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  sub_order_no  VARCHAR(40)   NOT NULL,
  order_id      BIGINT        NOT NULL,
  order_no      VARCHAR(32)   NOT NULL,
  user_id       BIGINT        NOT NULL,
  sub_type      VARCHAR(20)   NOT NULL COMMENT 'PHYSICAL / VIRTUAL',
  status        VARCHAR(20)   NOT NULL COMMENT '实物 WAIT_SHIP/SHIPPED/COMPLETED；虚拟 WAIT_FULFILL/FULFILLED；通用 REFUNDING/REFUNDED/CANCELLED',
  amount        DECIMAL(10,2) NOT NULL COMMENT '子单商品金额（运费归实物子单）',
  freight_amount DECIMAL(10,2) NOT NULL DEFAULT 0,
  tracking_no   VARCHAR(64)   NULL,
  shipped_at    DATETIME      NULL,
  received_at   DATETIME      NULL,
  fulfilled_at  DATETIME      NULL,
  created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_sub_order_no (sub_order_no),
  KEY idx_sub_order_order (order_id),
  KEY idx_sub_order_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商城子订单（履约维度）';

CREATE TABLE IF NOT EXISTS mall_order_item (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_id      BIGINT        NOT NULL,
  sub_order_id  BIGINT        NOT NULL,
  product_id    BIGINT        NOT NULL,
  sku_id        BIGINT        NOT NULL,
  product_name  VARCHAR(120)  NOT NULL,
  sku_name      VARCHAR(100)  NOT NULL,
  product_type  VARCHAR(20)   NOT NULL,
  virtual_type  VARCHAR(20)   NULL,
  image_url     VARCHAR(500),
  price         DECIMAL(10,2) NOT NULL,
  quantity      INT           NOT NULL,
  subtotal      DECIMAL(10,2) NOT NULL,
  created_at    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_order_item_order (order_id),
  KEY idx_order_item_sub (sub_order_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单明细';

CREATE TABLE IF NOT EXISTS mall_order_status_log (
  id           BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_no     VARCHAR(32)  NOT NULL,
  sub_order_no VARCHAR(40)  NULL,
  from_status  VARCHAR(20)  NULL,
  to_status    VARCHAR(20)  NOT NULL,
  operator     VARCHAR(50)  NOT NULL DEFAULT 'SYSTEM' COMMENT 'USER / ADMIN / SYSTEM',
  remark       VARCHAR(200),
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_status_log_order (order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='订单状态变更日志';

-- ---------------------------------------------------------------------------
-- 支付 / 退款
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mall_payment (
  id             BIGINT AUTO_INCREMENT PRIMARY KEY,
  pay_no         VARCHAR(40)   NOT NULL,
  order_id       BIGINT        NOT NULL,
  order_no       VARCHAR(32)   NOT NULL,
  user_id        BIGINT        NOT NULL,
  channel        VARCHAR(20)   NOT NULL COMMENT 'MOCK / WECHAT',
  amount         DECIMAL(10,2) NOT NULL,
  status         VARCHAR(20)   NOT NULL DEFAULT 'WAIT_PAY' COMMENT 'WAIT_PAY / SUCCESS / CLOSED',
  transaction_id VARCHAR(64)   NULL COMMENT '渠道交易号',
  code_url       VARCHAR(500)  NULL COMMENT '微信 Native 二维码链接',
  paid_at        DATETIME      NULL,
  created_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_payment_pay_no (pay_no),
  KEY idx_payment_order (order_id),
  KEY idx_payment_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='支付单';

CREATE TABLE IF NOT EXISTS mall_pay_notify_log (
  id              BIGINT AUTO_INCREMENT PRIMARY KEY,
  channel         VARCHAR(20)  NOT NULL,
  pay_no          VARCHAR(40)  NULL,
  order_no        VARCHAR(32)  NULL,
  raw_body        TEXT,
  signature_valid TINYINT      NOT NULL DEFAULT 0,
  processed       TINYINT      NOT NULL DEFAULT 0,
  error_msg       VARCHAR(300) NULL,
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_pay_notify_pay_no (pay_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='支付回调原始日志（审计/排障）';

CREATE TABLE IF NOT EXISTS mall_refund (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  refund_no        VARCHAR(40)   NOT NULL,
  order_id         BIGINT        NOT NULL,
  order_no         VARCHAR(32)   NOT NULL,
  sub_order_id     BIGINT        NOT NULL,
  sub_order_no     VARCHAR(40)   NOT NULL,
  user_id          BIGINT        NOT NULL,
  amount           DECIMAL(10,2) NOT NULL,
  reason           VARCHAR(200)  NOT NULL,
  status           VARCHAR(20)   NOT NULL DEFAULT 'APPLIED' COMMENT 'APPLIED / APPROVED / REJECTED / REFUNDING / SUCCESS / FAILED',
  reject_reason    VARCHAR(200)  NULL,
  channel_refund_id VARCHAR(64)  NULL,
  refunded_at      DATETIME      NULL,
  created_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_refund_no (refund_no),
  KEY idx_refund_sub_order (sub_order_id),
  KEY idx_refund_order (order_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='退款单';

-- ---------------------------------------------------------------------------
-- 营销：优惠券模板 / 用户券
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mall_coupon_template (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  name             VARCHAR(80)   NOT NULL,
  type             VARCHAR(20)   NOT NULL COMMENT 'FULL_REDUCTION 满减 / NO_THRESHOLD 无门槛 / DISCOUNT 折扣',
  threshold_amount DECIMAL(10,2) NOT NULL DEFAULT 0 COMMENT '使用门槛（0 为无门槛）',
  discount_amount  DECIMAL(10,2) NULL COMMENT '满减/无门槛减免金额',
  discount_rate    DECIMAL(4,2)  NULL COMMENT '折扣率，如 0.85 表示 85 折',
  max_discount     DECIMAL(10,2) NULL COMMENT '折扣券封顶金额',
  total            INT           NOT NULL DEFAULT 0 COMMENT '发行总量（0 不限）',
  claimed          INT           NOT NULL DEFAULT 0 COMMENT '已领取数量',
  per_user_limit   INT           NOT NULL DEFAULT 1 COMMENT '每人限领张数',
  valid_days       INT           NOT NULL DEFAULT 7 COMMENT '领取后有效天数',
  start_time       DATETIME      NOT NULL,
  end_time         DATETIME      NOT NULL,
  status           TINYINT       NOT NULL DEFAULT 1 COMMENT '1 启用 0 停用',
  created_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='优惠券模板';

CREATE TABLE IF NOT EXISTS mall_coupon (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  template_id BIGINT      NOT NULL,
  user_id     BIGINT      NOT NULL,
  status      VARCHAR(20) NOT NULL DEFAULT 'UNUSED' COMMENT 'UNUSED / USED / EXPIRED',
  order_no    VARCHAR(32) NULL,
  used_at     DATETIME    NULL,
  expire_time DATETIME    NOT NULL,
  created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_coupon_user_status (user_id, status),
  KEY idx_coupon_template (template_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户优惠券';

-- ---------------------------------------------------------------------------
-- 虚拟权益 / 库存流水 / 本地消息表
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mall_entitlement (
  id               BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id          BIGINT      NOT NULL,
  product_id       BIGINT      NOT NULL,
  sku_id           BIGINT      NOT NULL,
  order_no         VARCHAR(32) NOT NULL,
  sub_order_no     VARCHAR(40) NOT NULL,
  entitlement_type VARCHAR(20) NOT NULL COMMENT 'MEMBERSHIP / COURSE / PLAN',
  expire_at        DATETIME    NULL COMMENT '会员到期时间；买断类为 NULL',
  status           VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / EXPIRED / REVOKED',
  created_at       DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_entitlement_sub_order (sub_order_no, product_id, sku_id),
  KEY idx_entitlement_user (user_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='虚拟商品权益';

CREATE TABLE IF NOT EXISTS mall_stock_flow (
  id          BIGINT AUTO_INCREMENT PRIMARY KEY,
  sku_id      BIGINT      NOT NULL,
  item_id     BIGINT      NULL COMMENT '秒杀活动商品 id（普通商品为 NULL）',
  biz_type    VARCHAR(30) NOT NULL COMMENT 'NORMAL_DEDUCT / NORMAL_RESTORE / SECKILL_DEDUCT / SECKILL_RESTORE / REFUND_RESTORE',
  biz_no      VARCHAR(40) NOT NULL COMMENT '订单号 / 退款单号 / 请求 id',
  change_qty  INT         NOT NULL COMMENT '正数回补，负数扣减',
  created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_stock_flow_sku (sku_id),
  KEY idx_stock_flow_biz (biz_type, biz_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='库存变动流水（对账用）';

CREATE TABLE IF NOT EXISTS mall_outbox (
  id            BIGINT AUTO_INCREMENT PRIMARY KEY,
  event_id      VARCHAR(40)  NOT NULL,
  exchange      VARCHAR(80)  NOT NULL,
  routing_key   VARCHAR(80)  NOT NULL,
  payload       TEXT         NOT NULL,
  status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / SENT / FAILED',
  retry_count   INT          NOT NULL DEFAULT 0,
  next_retry_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_outbox_event (event_id),
  KEY idx_outbox_status_next (status, next_retry_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='本地消息表（outbox）';
