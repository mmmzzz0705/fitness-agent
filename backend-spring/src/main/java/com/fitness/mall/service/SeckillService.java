package com.fitness.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.common.BusinessException;
import com.fitness.mall.config.MallProperties;
import com.fitness.mall.config.MallRedisKeys;
import com.fitness.mall.dto.SeckillAdminSessionVO;
import com.fitness.mall.dto.SeckillItemRequest;
import com.fitness.mall.dto.SeckillItemVO;
import com.fitness.mall.dto.SeckillOrderRequest;
import com.fitness.mall.dto.SeckillOrderResponse;
import com.fitness.mall.dto.SeckillResultVO;
import com.fitness.mall.dto.SeckillSessionRequest;
import com.fitness.mall.dto.SeckillSessionVO;
import com.fitness.mall.entity.MallAddress;
import com.fitness.mall.entity.MallOrder;
import com.fitness.mall.entity.MallOrderItem;
import com.fitness.mall.entity.MallOrderStatusLog;
import com.fitness.mall.entity.MallProduct;
import com.fitness.mall.entity.MallSeckillItem;
import com.fitness.mall.entity.MallSeckillRecord;
import com.fitness.mall.entity.MallSeckillSession;
import com.fitness.mall.entity.MallSku;
import com.fitness.mall.entity.MallStockFlow;
import com.fitness.mall.entity.MallSubOrder;
import com.fitness.mall.enums.OrderStatus;
import com.fitness.mall.enums.OrderType;
import com.fitness.mall.enums.StockBizType;
import com.fitness.mall.mapper.MallOrderItemMapper;
import com.fitness.mall.mapper.MallOrderMapper;
import com.fitness.mall.mapper.MallOrderStatusLogMapper;
import com.fitness.mall.mapper.MallProductMapper;
import com.fitness.mall.mapper.MallSeckillItemMapper;
import com.fitness.mall.mapper.MallSeckillRecordMapper;
import com.fitness.mall.mapper.MallSeckillSessionMapper;
import com.fitness.mall.mapper.MallSkuMapper;
import com.fitness.mall.mapper.MallStockFlowMapper;
import com.fitness.mall.mapper.MallSubOrderMapper;
import com.fitness.mall.mq.MallEvent;
import com.fitness.mall.mq.MallMqConstants;
import com.fitness.mall.support.CaptchaService;
import com.fitness.mall.support.MallAmountCalculator;
import com.fitness.mall.support.MallCache;
import com.fitness.mall.support.MallNoGenerator;
import com.fitness.mall.support.RiskService;
import com.fitness.mall.support.SeckillStockSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 秒杀核心：场次/活动管理、预热、动态路径、验证码、限流、黑名单、Lua 预扣、
 * 异步建单（MQ 消费调用）、回补与对账。
 */
@Service
public class SeckillService {

    private static final Logger log = LoggerFactory.getLogger(SeckillService.class);

    private final MallSeckillSessionMapper sessionMapper;
    private final MallSeckillItemMapper itemMapper;
    private final MallSeckillRecordMapper recordMapper;
    private final MallSkuMapper skuMapper;
    private final MallProductMapper productMapper;
    private final MallOrderMapper orderMapper;
    private final MallSubOrderMapper subOrderMapper;
    private final MallOrderItemMapper orderItemMapper;
    private final MallOrderStatusLogMapper statusLogMapper;
    private final MallStockFlowMapper stockFlowMapper;
    private final AddressService addressService;
    private final OutboxService outboxService;
    private final SeckillStockSupport stockSupport;
    private final CaptchaService captchaService;
    private final RiskService riskService;
    private final MallProperties properties;
    private final MallCache cache;
    private final ObjectMapper objectMapper;
    private final StringRedisTemplate redis;
    private final TransactionTemplate transactionTemplate;

    public SeckillService(MallSeckillSessionMapper sessionMapper, MallSeckillItemMapper itemMapper,
                          MallSeckillRecordMapper recordMapper, MallSkuMapper skuMapper,
                          MallProductMapper productMapper, MallOrderMapper orderMapper,
                          MallSubOrderMapper subOrderMapper, MallOrderItemMapper orderItemMapper,
                          MallOrderStatusLogMapper statusLogMapper, MallStockFlowMapper stockFlowMapper,
                          AddressService addressService, OutboxService outboxService,
                          SeckillStockSupport stockSupport, CaptchaService captchaService,
                          RiskService riskService, MallProperties properties, MallCache cache,
                          ObjectMapper objectMapper, StringRedisTemplate redis,
                          PlatformTransactionManager transactionManager) {
        this.sessionMapper = sessionMapper;
        this.itemMapper = itemMapper;
        this.recordMapper = recordMapper;
        this.skuMapper = skuMapper;
        this.productMapper = productMapper;
        this.orderMapper = orderMapper;
        this.subOrderMapper = subOrderMapper;
        this.orderItemMapper = orderItemMapper;
        this.statusLogMapper = statusLogMapper;
        this.stockFlowMapper = stockFlowMapper;
        this.addressService = addressService;
        this.outboxService = outboxService;
        this.stockSupport = stockSupport;
        this.captchaService = captchaService;
        this.riskService = riskService;
        this.properties = properties;
        this.cache = cache;
        this.objectMapper = objectMapper;
        this.redis = redis;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    // ------------------------------------------------------------------ 用户端：场次查询

    public List<SeckillSessionVO> listUserSessions() {
        LocalDateTime now = LocalDateTime.now();
        List<MallSeckillSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<MallSeckillSession>()
                .eq(MallSeckillSession::getStatus, 1)
                .ge(MallSeckillSession::getEndTime, now)
                .orderByAsc(MallSeckillSession::getStartTime));
        List<SeckillSessionVO> result = new ArrayList<>();
        for (MallSeckillSession session : sessions) {
            result.add(buildUserSessionVO(session, now));
        }
        return result;
    }

    public SeckillSessionVO getUserSession(Long sessionId) {
        MallSeckillSession session = sessionMapper.selectById(sessionId);
        if (session == null || session.getStatus() == null || session.getStatus() != 1) {
            throw new BusinessException(404, "秒杀场次不存在");
        }
        return buildUserSessionVO(session, LocalDateTime.now());
    }

    private SeckillSessionVO buildUserSessionVO(MallSeckillSession session, LocalDateTime now) {
        List<MallSeckillItem> items = itemMapper.selectList(new LambdaQueryWrapper<MallSeckillItem>()
                .eq(MallSeckillItem::getSessionId, session.getId()).eq(MallSeckillItem::getStatus, 1)
                .orderByAsc(MallSeckillItem::getSortOrder).orderByAsc(MallSeckillItem::getId));
        List<SeckillItemVO> itemVOs = new ArrayList<>();
        if (!items.isEmpty()) {
            List<Long> skuIds = items.stream().map(MallSeckillItem::getSkuId).distinct().collect(Collectors.toList());
            Map<Long, MallSku> skuMap = skuMapper.selectBatchIds(skuIds).stream()
                    .collect(Collectors.toMap(MallSku::getId, Function.identity()));
            List<Long> productIds = items.stream().map(MallSeckillItem::getProductId).distinct().collect(Collectors.toList());
            Map<Long, MallProduct> productMap = productMapper.selectBatchIds(productIds).stream()
                    .collect(Collectors.toMap(MallProduct::getId, Function.identity()));
            for (MallSeckillItem item : items) {
                MallSku sku = skuMap.get(item.getSkuId());
                MallProduct product = productMap.get(item.getProductId());
                Long remaining = stockSupport.remainingStock(item.getId());
                if (remaining == null) {
                    int sold = item.getSold() == null ? 0 : item.getSold();
                    remaining = (long) Math.max(0, item.getStock() - sold);
                }
                itemVOs.add(new SeckillItemVO(
                        item.getId(), item.getSkuId(), item.getProductId(),
                        product == null ? null : product.getName(),
                        sku == null ? null : sku.getName(),
                        sku == null ? null : sku.getImageUrl(),
                        product == null ? null : product.getProductType(),
                        sku == null ? null : sku.getOriginalPrice(),
                        item.getSeckillPrice(), item.getStock(), item.getSold(),
                        remaining, item.getLimitPerUser()));
            }
        }
        return new SeckillSessionVO(session, phaseOf(session, now), itemVOs);
    }

    private String phaseOf(MallSeckillSession session, LocalDateTime now) {
        if (now.isBefore(session.getStartTime())) {
            return "UPCOMING";
        }
        if (now.isAfter(session.getEndTime())) {
            return "ENDED";
        }
        return "ACTIVE";
    }

    /** 获取动态秒杀路径 token（开始前 5 分钟才可见） */
    public String path(Long sessionId) {
        MallSeckillSession session = sessionMapper.selectById(sessionId);
        if (session == null || session.getStatus() == null || session.getStatus() != 1) {
            throw new BusinessException(404, "秒杀场次不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isAfter(session.getEndTime())) {
            throw new BusinessException(400, "秒杀已结束");
        }
        if (now.isBefore(session.getStartTime().minusMinutes(5))) {
            throw new BusinessException(400, "秒杀尚未开始，开场前 5 分钟开放入口");
        }
        return ensurePath(session);
    }

    private String ensurePath(MallSeckillSession session) {
        String key = MallRedisKeys.seckillPath(session.getId());
        String token = redis.opsForValue().get(key);
        if (token != null) {
            return token;
        }
        String newToken = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        long ttl = Math.max(60, Duration.between(LocalDateTime.now(), session.getEndTime()).getSeconds() + 3600);
        Boolean ok = redis.opsForValue().setIfAbsent(key, newToken, Duration.ofSeconds(ttl));
        if (Boolean.TRUE.equals(ok)) {
            return newToken;
        }
        String existing = redis.opsForValue().get(key);
        return existing == null ? newToken : existing;
    }

    // ------------------------------------------------------------------ 用户端：秒杀下单

    public SeckillOrderResponse placeOrder(Long userId, String ip, Long sessionId, String pathToken, Long itemId,
                                           SeckillOrderRequest req) {
        String expectedPath = redis.opsForValue().get(MallRedisKeys.seckillPath(sessionId));
        if (expectedPath == null || !expectedPath.equals(pathToken)) {
            throw new BusinessException(403, "秒杀入口已失效，请刷新页面后重试");
        }
        MallSeckillSession session = sessionMapper.selectById(sessionId);
        if (session == null || session.getStatus() == null || session.getStatus() != 1) {
            throw new BusinessException(404, "秒杀场次不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(session.getStartTime())) {
            throw new BusinessException(400, "秒杀尚未开始");
        }
        if (now.isAfter(session.getEndTime())) {
            throw new BusinessException(400, "秒杀已结束");
        }
        MallSeckillItem item = itemMapper.selectById(itemId);
        if (item == null || !sessionId.equals(item.getSessionId())
                || item.getStatus() == null || item.getStatus() != 1) {
            throw new BusinessException(404, "秒杀商品不存在");
        }

        riskService.assertNotBlocked(userId, ip);
        MallProperties.RateLimit rl = properties.getSeckill().getRateLimit();
        if (rl.isEnabled()) {
            if (!stockSupport.allowRateLimit("user", String.valueOf(userId), 10_000L, rl.getUserPer10s())) {
                throw new BusinessException(429, "操作过于频繁，请稍后再试");
            }
            if (ip != null && !ip.isBlank()
                    && !stockSupport.allowRateLimit("ip", ip, 10_000L, rl.getIpPer10s())) {
                throw new BusinessException(429, "当前网络请求过于频繁，请稍后再试");
            }
        }
        if (properties.getSeckill().isCaptchaEnabled()) {
            captchaService.verify(req.captchaId(), req.captchaAnswer());
        }
        int qty = req.quantity() == null ? 1 : req.quantity();
        if (qty < 1 || qty > item.getLimitPerUser()) {
            throw new BusinessException(400, "购买数量超出限购（每人限购 " + item.getLimitPerUser() + " 件）");
        }
        String idemKey = MallRedisKeys.idempotent(userId, req.requestId());
        Boolean first = redis.opsForValue().setIfAbsent(idemKey, "1", Duration.ofMinutes(5));
        if (!Boolean.TRUE.equals(first)) {
            throw new BusinessException(409, "请勿重复提交");
        }
        Long addressId = null;
        if (req.addressId() != null) {
            MallAddress address = addressService.getOwned(userId, req.addressId());
            addressId = address.getId();
        }

        long code = stockSupport.reserve(itemId, userId, qty, item.getLimitPerUser());
        if (code == 1) {
            redis.delete(idemKey);
            throw new BusinessException(409, "手慢了，商品已抢光");
        }
        if (code == 2) {
            redis.delete(idemKey);
            throw new BusinessException(409, "超出限购数量");
        }
        if (code != 0) {
            redis.delete(idemKey);
            throw new BusinessException(400, "秒杀活动尚未开始，请稍候");
        }

        final Long finalAddressId = addressId;
        try {
            transactionTemplate.executeWithoutResult(status -> {
                MallSeckillRecord rec = new MallSeckillRecord();
                rec.setSessionId(sessionId);
                rec.setItemId(itemId);
                rec.setUserId(userId);
                rec.setRequestId(req.requestId());
                rec.setQuantity(qty);
                rec.setStatus("RESERVED");
                recordMapper.insert(rec);
                Map<String, Object> payload = new java.util.HashMap<>();
                payload.put("requestId", req.requestId());
                payload.put("addressId", finalAddressId == null ? 0L : finalAddressId);
                outboxService.append(MallMqConstants.EXCHANGE, MallMqConstants.RK_ORDER_CREATE,
                        MallEvent.of(MallMqConstants.TYPE_SECKILL_ORDER_CREATE, payload));
            });
        } catch (DataIntegrityViolationException e) {
            stockSupport.restore(itemId, userId, qty);
            redis.delete(idemKey);
            throw new BusinessException(409, "您已参与过该商品的秒杀");
        } catch (RuntimeException e) {
            stockSupport.restore(itemId, userId, qty);
            redis.delete(idemKey);
            throw e;
        }
        redis.opsForValue().set(MallRedisKeys.seckillResult(req.requestId()), "PENDING", Duration.ofMinutes(10));
        return new SeckillOrderResponse(req.requestId(), "QUEUED");
    }

    public SeckillResultVO getResult(String requestId) {
        String value = redis.opsForValue().get(MallRedisKeys.seckillResult(requestId));
        if (value == null || "PENDING".equals(value)) {
            return new SeckillResultVO(requestId, "PENDING", null, "排队中，请稍候");
        }
        if (value.startsWith("FAIL:")) {
            return new SeckillResultVO(requestId, "FAILED", null, value.substring(5));
        }
        return new SeckillResultVO(requestId, "CREATED", value, "下单成功");
    }

    // ------------------------------------------------------------------ 异步建单（MQ 消费调用）

    @Transactional
    public void createOrderFromRecord(String requestId, Long addressId) {
        MallSeckillRecord rec = recordMapper.selectOne(new LambdaQueryWrapper<MallSeckillRecord>()
                .eq(MallSeckillRecord::getRequestId, requestId));
        if (rec == null) {
            log.warn("seckill order create skipped, record not found: requestId={}", requestId);
            return;
        }
        if (!"RESERVED".equals(rec.getStatus())) {
            log.info("seckill order create skipped, record status={}: requestId={}", rec.getStatus(), requestId);
            return;
        }
        MallSeckillSession session = sessionMapper.selectById(rec.getSessionId());
        MallSeckillItem item = itemMapper.selectById(rec.getItemId());
        MallSku sku = item == null ? null : skuMapper.selectById(item.getSkuId());
        MallProduct product = sku == null ? null : productMapper.selectById(sku.getProductId());
        if (session == null || item == null || sku == null || product == null) {
            log.error("seckill order create aborted, master data missing: requestId={}", requestId);
            compensateRecord(rec, "活动或商品信息异常，已自动释放");
            return;
        }
        int qty = rec.getQuantity() == null ? 1 : rec.getQuantity();
        LocalDateTime now = LocalDateTime.now();
        BigDecimal goodsAmount = item.getSeckillPrice().multiply(BigDecimal.valueOf(qty))
                .setScale(2, RoundingMode.HALF_UP);
        boolean physical = "PHYSICAL".equals(product.getProductType());
        BigDecimal freight = physical
                ? MallAmountCalculator.freight(goodsAmount, properties.getFreight())
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal payAmount = MallAmountCalculator.payable(goodsAmount, BigDecimal.ZERO, freight);

        MallOrder order = new MallOrder();
        order.setOrderNo(MallNoGenerator.orderNo());
        order.setUserId(rec.getUserId());
        order.setOrderType(OrderType.SECKILL.name());
        order.setStatus(OrderStatus.WAIT_PAY.name());
        order.setGoodsAmount(goodsAmount);
        order.setFreightAmount(freight);
        order.setDiscountAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        order.setPayAmount(payAmount);
        order.setExpireTime(now.plusMinutes(properties.getOrder().getSeckillExpireMinutes()));
        order.setAddressSnapshot(addressSnapshot(rec.getUserId(), addressId));
        order.setRemark("秒杀场次：" + session.getName());
        order.setVersion(0);
        orderMapper.insert(order);

        MallSubOrder sub = new MallSubOrder();
        sub.setSubOrderNo(MallNoGenerator.subOrderNo());
        sub.setOrderId(order.getId());
        sub.setOrderNo(order.getOrderNo());
        sub.setUserId(rec.getUserId());
        sub.setSubType(physical ? "PHYSICAL" : "VIRTUAL");
        sub.setStatus(physical ? "WAIT_SHIP" : "WAIT_FULFILL");
        sub.setAmount(goodsAmount);
        sub.setFreightAmount(freight);
        subOrderMapper.insert(sub);

        MallOrderItem orderItem = new MallOrderItem();
        orderItem.setOrderId(order.getId());
        orderItem.setSubOrderId(sub.getId());
        orderItem.setProductId(product.getId());
        orderItem.setSkuId(sku.getId());
        orderItem.setProductName(product.getName());
        orderItem.setSkuName(sku.getName());
        orderItem.setProductType(product.getProductType());
        orderItem.setVirtualType(product.getVirtualType());
        orderItem.setImageUrl(sku.getImageUrl());
        orderItem.setPrice(item.getSeckillPrice());
        orderItem.setQuantity(qty);
        orderItem.setSubtotal(goodsAmount);
        orderItemMapper.insert(orderItem);

        int updated = recordMapper.update(null, new LambdaUpdateWrapper<MallSeckillRecord>()
                .eq(MallSeckillRecord::getId, rec.getId())
                .eq(MallSeckillRecord::getStatus, "RESERVED")
                .set(MallSeckillRecord::getStatus, "CREATED")
                .set(MallSeckillRecord::getOrderNo, order.getOrderNo()));
        if (updated == 0) {
            throw new IllegalStateException("seckill record already processed: " + requestId);
        }
        itemMapper.update(null, new LambdaUpdateWrapper<MallSeckillItem>()
                .eq(MallSeckillItem::getId, item.getId())
                .setSql("sold = sold + " + qty));
        addStockFlow(sku.getId(), item.getId(), StockBizType.SECKILL_DEDUCT, order.getOrderNo(), -qty);
        addStatusLog(order.getOrderNo(), null, OrderStatus.WAIT_PAY.name(), "创建秒杀订单");
        outboxService.append(MallMqConstants.EXCHANGE, MallMqConstants.RK_ORDER_CLOSE_DELAY_5M,
                MallEvent.of(MallMqConstants.TYPE_ORDER_CLOSE, Map.of("orderNo", order.getOrderNo())));
        redis.opsForValue().set(MallRedisKeys.seckillResult(requestId), order.getOrderNo(), Duration.ofMinutes(10));
        cache.evict(MallRedisKeys.product(product.getId()));
    }

    /** 预扣记录补偿：Lua 回补 + 记录 CANCELLED + 结果置 FAILED（幂等） */
    public void compensateRecord(MallSeckillRecord rec, String reason) {
        int updated = recordMapper.update(null, new LambdaUpdateWrapper<MallSeckillRecord>()
                .eq(MallSeckillRecord::getId, rec.getId())
                .eq(MallSeckillRecord::getStatus, "RESERVED")
                .set(MallSeckillRecord::getStatus, "CANCELLED"));
        if (updated == 0) {
            return;
        }
        stockSupport.restore(rec.getItemId(), rec.getUserId(), rec.getQuantity() == null ? 1 : rec.getQuantity());
        redis.opsForValue().set(MallRedisKeys.seckillResult(rec.getRequestId()), "FAIL:" + reason, Duration.ofMinutes(10));
        log.warn("seckill record compensated: requestId={} reason={}", rec.getRequestId(), reason);
    }

    /** 定时对账：补偿残留 RESERVED + 校验库存不变量 */
    public void reconcile() {
        LocalDateTime now = LocalDateTime.now();
        List<MallSeckillRecord> stale = recordMapper.selectList(new LambdaQueryWrapper<MallSeckillRecord>()
                .eq(MallSeckillRecord::getStatus, "RESERVED")
                .lt(MallSeckillRecord::getCreatedAt, now.minusMinutes(2))
                .last("LIMIT 100"));
        for (MallSeckillRecord rec : stale) {
            compensateRecord(rec, "建单超时，已自动释放");
        }
        List<MallSeckillSession> activeSessions = sessionMapper.selectList(new LambdaQueryWrapper<MallSeckillSession>()
                .eq(MallSeckillSession::getStatus, 1)
                .le(MallSeckillSession::getStartTime, now)
                .ge(MallSeckillSession::getEndTime, now));
        for (MallSeckillSession session : activeSessions) {
            List<MallSeckillItem> items = itemMapper.selectList(new LambdaQueryWrapper<MallSeckillItem>()
                    .eq(MallSeckillItem::getSessionId, session.getId()).eq(MallSeckillItem::getStatus, 1));
            for (MallSeckillItem item : items) {
                Long redisStock = stockSupport.remainingStock(item.getId());
                if (redisStock == null) {
                    continue;
                }
                long reserved = recordMapper.selectList(new LambdaQueryWrapper<MallSeckillRecord>()
                                .eq(MallSeckillRecord::getItemId, item.getId())
                                .eq(MallSeckillRecord::getStatus, "RESERVED"))
                        .stream().mapToLong(r -> r.getQuantity() == null ? 1 : r.getQuantity()).sum();
                int sold = item.getSold() == null ? 0 : item.getSold();
                long expected = item.getStock() - sold - reserved;
                if (redisStock != expected) {
                    log.error("seckill stock mismatch: itemId={} redisStock={} dbExpected={} stock={} sold={} reserved={}",
                            item.getId(), redisStock, expected, item.getStock(), sold, reserved);
                }
            }
        }
    }

    // ------------------------------------------------------------------ 管理端：场次管理

    public List<SeckillAdminSessionVO> adminListSessions() {
        LocalDateTime now = LocalDateTime.now();
        List<MallSeckillSession> sessions = sessionMapper.selectList(new LambdaQueryWrapper<MallSeckillSession>()
                .orderByDesc(MallSeckillSession::getStartTime));
        List<SeckillAdminSessionVO> result = new ArrayList<>();
        for (MallSeckillSession session : sessions) {
            List<MallSeckillItem> items = itemMapper.selectList(new LambdaQueryWrapper<MallSeckillItem>()
                    .eq(MallSeckillItem::getSessionId, session.getId()).orderByAsc(MallSeckillItem::getSortOrder));
            result.add(new SeckillAdminSessionVO(session, phaseOf(session, now), items));
        }
        return result;
    }

    public SeckillAdminSessionVO adminSessionDetail(Long id) {
        MallSeckillSession session = sessionMapper.selectById(id);
        if (session == null) {
            throw new BusinessException(404, "秒杀场次不存在");
        }
        List<MallSeckillItem> items = itemMapper.selectList(new LambdaQueryWrapper<MallSeckillItem>()
                .eq(MallSeckillItem::getSessionId, id).orderByAsc(MallSeckillItem::getSortOrder));
        return new SeckillAdminSessionVO(session, phaseOf(session, LocalDateTime.now()), items);
    }

    @Transactional
    public SeckillAdminSessionVO createSession(SeckillSessionRequest req) {
        validateSessionRequest(req);
        MallSeckillSession session = new MallSeckillSession();
        session.setName(req.name().trim());
        session.setStartTime(req.startTime());
        session.setEndTime(req.endTime());
        session.setStatus(req.status() == null ? 1 : req.status());
        sessionMapper.insert(session);
        for (SeckillItemRequest ir : req.items()) {
            insertItem(session.getId(), ir);
        }
        return adminSessionDetail(session.getId());
    }

    @Transactional
    public SeckillAdminSessionVO updateSession(Long id, SeckillSessionRequest req) {
        MallSeckillSession session = sessionMapper.selectById(id);
        if (session == null) {
            throw new BusinessException(404, "秒杀场次不存在");
        }
        validateSessionRequest(req);
        session.setName(req.name().trim());
        session.setStartTime(req.startTime());
        session.setEndTime(req.endTime());
        if (req.status() != null) {
            session.setStatus(req.status());
        }
        sessionMapper.updateById(session);
        List<MallSeckillItem> existing = itemMapper.selectList(new LambdaQueryWrapper<MallSeckillItem>()
                .eq(MallSeckillItem::getSessionId, id));
        Set<Long> keepIds = new HashSet<>();
        for (SeckillItemRequest ir : req.items()) {
            MallSeckillItem old = ir.id() == null ? null
                    : existing.stream().filter(i -> i.getId().equals(ir.id())).findFirst().orElse(null);
            if (old != null) {
                MallSku sku = skuMapper.selectById(ir.skuId());
                if (sku == null) {
                    throw new BusinessException(400, "SKU 不存在: " + ir.skuId());
                }
                old.setSkuId(ir.skuId());
                old.setProductId(sku.getProductId());
                old.setSeckillPrice(ir.seckillPrice());
                old.setStock(ir.stock());
                old.setLimitPerUser(ir.limitPerUser());
                old.setSortOrder(ir.sortOrder() == null ? 0 : ir.sortOrder());
                old.setStatus(ir.status() == null ? 1 : ir.status());
                itemMapper.updateById(old);
                keepIds.add(old.getId());
            } else {
                keepIds.add(insertItem(id, ir).getId());
            }
        }
        for (MallSeckillItem old : existing) {
            if (keepIds.contains(old.getId())) {
                continue;
            }
            Long recordCount = recordMapper.selectCount(new LambdaQueryWrapper<MallSeckillRecord>()
                    .eq(MallSeckillRecord::getItemId, old.getId()));
            if (recordCount != null && recordCount > 0) {
                old.setStatus(0);
                itemMapper.updateById(old);
            } else {
                itemMapper.deleteById(old.getId());
            }
        }
        return adminSessionDetail(id);
    }

    /** 预热活动库存到 Redis 并生成动态路径，返回剩余库存与 pathToken */
    public Map<String, Object> preheat(Long sessionId, Long itemId) {
        MallSeckillSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BusinessException(404, "秒杀场次不存在");
        }
        MallSeckillItem item = itemMapper.selectById(itemId);
        if (item == null || !sessionId.equals(item.getSessionId())) {
            throw new BusinessException(404, "秒杀活动商品不存在");
        }
        if (session.getEndTime().isBefore(LocalDateTime.now())) {
            throw new BusinessException(400, "场次已结束，无法预热");
        }
        int sold = item.getSold() == null ? 0 : item.getSold();
        int remaining = Math.max(0, item.getStock() - sold);
        long ttl = Math.max(60, Duration.between(LocalDateTime.now(), session.getEndTime()).getSeconds() + 3600);
        stockSupport.preheat(itemId, remaining, ttl);
        String pathToken = ensurePath(session);
        log.info("seckill preheated: sessionId={} itemId={} stock={} ttl={}s", sessionId, itemId, remaining, ttl);
        return Map.of("itemId", itemId, "remaining", remaining, "pathToken", pathToken);
    }

    public Map<String, Object> preheatByItem(Long itemId) {
        MallSeckillItem item = itemMapper.selectById(itemId);
        if (item == null) {
            throw new BusinessException(404, "秒杀活动商品不存在");
        }
        return preheat(item.getSessionId(), itemId);
    }

    private void validateSessionRequest(SeckillSessionRequest req) {
        if (!req.endTime().isAfter(req.startTime())) {
            throw new BusinessException(400, "结束时间必须晚于开始时间");
        }
        Set<Long> skuIds = new HashSet<>();
        for (SeckillItemRequest ir : req.items()) {
            if (!skuIds.add(ir.skuId())) {
                throw new BusinessException(400, "同一场次中 SKU 不能重复: " + ir.skuId());
            }
        }
    }

    private MallSeckillItem insertItem(Long sessionId, SeckillItemRequest ir) {
        MallSku sku = skuMapper.selectById(ir.skuId());
        if (sku == null) {
            throw new BusinessException(400, "SKU 不存在: " + ir.skuId());
        }
        MallSeckillItem item = new MallSeckillItem();
        item.setSessionId(sessionId);
        item.setSkuId(sku.getId());
        item.setProductId(sku.getProductId());
        item.setSeckillPrice(ir.seckillPrice());
        item.setStock(ir.stock());
        item.setSold(0);
        item.setLimitPerUser(ir.limitPerUser());
        item.setSortOrder(ir.sortOrder() == null ? 0 : ir.sortOrder());
        item.setStatus(ir.status() == null ? 1 : ir.status());
        itemMapper.insert(item);
        return item;
    }

    private String addressSnapshot(Long userId, Long addressId) {
        if (addressId == null || addressId <= 0) {
            return null;
        }
        try {
            MallAddress address = addressService.getOwned(userId, addressId);
            return objectMapper.writeValueAsString(address);
        } catch (BusinessException | JsonProcessingException e) {
            log.warn("seckill address snapshot skipped: userId={} addressId={} reason={}", userId, addressId, e.getMessage());
            return null;
        }
    }

    private void addStockFlow(Long skuId, Long itemId, StockBizType bizType, String bizNo, int changeQty) {
        MallStockFlow flow = new MallStockFlow();
        flow.setSkuId(skuId);
        flow.setItemId(itemId);
        flow.setBizType(bizType.name());
        flow.setBizNo(bizNo);
        flow.setChangeQty(changeQty);
        stockFlowMapper.insert(flow);
    }

    private void addStatusLog(String orderNo, String subOrderNo, String toStatus, String remark) {
        MallOrderStatusLog row = new MallOrderStatusLog();
        row.setOrderNo(orderNo);
        row.setSubOrderNo(subOrderNo);
        row.setToStatus(toStatus);
        row.setOperator("SYSTEM");
        row.setRemark(remark);
        statusLogMapper.insert(row);
    }
}
