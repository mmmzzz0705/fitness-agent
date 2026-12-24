package com.fitness.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.common.BusinessException;
import com.fitness.common.PageVO;
import com.fitness.mall.config.MallProperties;
import com.fitness.mall.config.MallRedisKeys;
import com.fitness.mall.dto.OrderCreateRequest;
import com.fitness.mall.dto.OrderDetailVO;
import com.fitness.mall.dto.OrderItemRequest;
import com.fitness.mall.dto.OrderPreviewRequest;
import com.fitness.mall.dto.OrderPreviewVO;
import com.fitness.mall.dto.PreviewItemVO;
import com.fitness.mall.entity.MallAddress;
import com.fitness.mall.entity.MallCoupon;
import com.fitness.mall.entity.MallCouponTemplate;
import com.fitness.mall.entity.MallOrder;
import com.fitness.mall.entity.MallOrderItem;
import com.fitness.mall.entity.MallOrderStatusLog;
import com.fitness.mall.entity.MallPayment;
import com.fitness.mall.entity.MallProduct;
import com.fitness.mall.entity.MallRefund;
import com.fitness.mall.entity.MallSeckillItem;
import com.fitness.mall.entity.MallSeckillRecord;
import com.fitness.mall.entity.MallSku;
import com.fitness.mall.entity.MallStockFlow;
import com.fitness.mall.entity.MallSubOrder;
import com.fitness.mall.enums.OrderStatus;
import com.fitness.mall.enums.OrderType;
import com.fitness.mall.enums.StockBizType;
import com.fitness.mall.mapper.MallOrderItemMapper;
import com.fitness.mall.mapper.MallOrderMapper;
import com.fitness.mall.mapper.MallOrderStatusLogMapper;
import com.fitness.mall.mapper.MallPaymentMapper;
import com.fitness.mall.mapper.MallProductMapper;
import com.fitness.mall.mapper.MallRefundMapper;
import com.fitness.mall.mapper.MallSeckillItemMapper;
import com.fitness.mall.mapper.MallSeckillRecordMapper;
import com.fitness.mall.mapper.MallSkuMapper;
import com.fitness.mall.mapper.MallStockFlowMapper;
import com.fitness.mall.mapper.MallSubOrderMapper;
import com.fitness.mall.mq.MallEvent;
import com.fitness.mall.mq.MallMqConstants;
import com.fitness.mall.support.MallAmountCalculator;
import com.fitness.mall.support.MallCache;
import com.fitness.mall.support.MallNoGenerator;
import com.fitness.mall.support.SeckillStockSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 订单核心：结算试算、普通下单（DB 扣库存 + outbox 延迟关单）、取消/超时关单、发货/收货、查询。
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final MallOrderMapper orderMapper;
    private final MallSubOrderMapper subOrderMapper;
    private final MallOrderItemMapper orderItemMapper;
    private final MallOrderStatusLogMapper statusLogMapper;
    private final MallSkuMapper skuMapper;
    private final MallProductMapper productMapper;
    private final MallStockFlowMapper stockFlowMapper;
    private final MallPaymentMapper paymentMapper;
    private final MallRefundMapper refundMapper;
    private final MallSeckillRecordMapper seckillRecordMapper;
    private final MallSeckillItemMapper seckillItemMapper;
    private final AddressService addressService;
    private final CouponService couponService;
    private final OutboxService outboxService;
    private final MallProperties properties;
    private final MallCache cache;
    private final ObjectMapper objectMapper;
    private final StringRedisTemplate redis;
    private final SeckillStockSupport stockSupport;

    public OrderService(MallOrderMapper orderMapper, MallSubOrderMapper subOrderMapper,
                        MallOrderItemMapper orderItemMapper, MallOrderStatusLogMapper statusLogMapper,
                        MallSkuMapper skuMapper, MallProductMapper productMapper,
                        MallStockFlowMapper stockFlowMapper, MallPaymentMapper paymentMapper,
                        MallRefundMapper refundMapper, MallSeckillRecordMapper seckillRecordMapper,
                        MallSeckillItemMapper seckillItemMapper, AddressService addressService,
                        CouponService couponService, OutboxService outboxService,
                        MallProperties properties, MallCache cache, ObjectMapper objectMapper,
                        StringRedisTemplate redis, SeckillStockSupport stockSupport) {
        this.orderMapper = orderMapper;
        this.subOrderMapper = subOrderMapper;
        this.orderItemMapper = orderItemMapper;
        this.statusLogMapper = statusLogMapper;
        this.skuMapper = skuMapper;
        this.productMapper = productMapper;
        this.stockFlowMapper = stockFlowMapper;
        this.paymentMapper = paymentMapper;
        this.refundMapper = refundMapper;
        this.seckillRecordMapper = seckillRecordMapper;
        this.seckillItemMapper = seckillItemMapper;
        this.addressService = addressService;
        this.couponService = couponService;
        this.outboxService = outboxService;
        this.properties = properties;
        this.cache = cache;
        this.objectMapper = objectMapper;
        this.redis = redis;
        this.stockSupport = stockSupport;
    }

    // ------------------------------------------------------------------ 试算

    public OrderPreviewVO preview(Long userId, OrderPreviewRequest req) {
        LinkedHashMap<Long, Integer> merged = mergeItems(req.items());
        List<Line> lines = loadLines(merged);
        BigDecimal goodsAmount = sumSubtotal(lines);
        BigDecimal physicalAmount = sumPhysical(lines);
        BigDecimal freight = MallAmountCalculator.freight(physicalAmount, properties.getFreight());

        BigDecimal discount = BigDecimal.ZERO;
        if (req.couponId() != null) {
            MallCoupon coupon = couponService.requireUsable(userId, req.couponId());
            MallCouponTemplate tpl = couponService.getTemplate(coupon.getTemplateId());
            discount = MallAmountCalculator.couponDiscount(tpl, goodsAmount);
            if (discount.signum() <= 0) {
                throw new BusinessException(400, "优惠券不满足使用条件");
            }
        }
        BigDecimal payAmount = MallAmountCalculator.payable(goodsAmount, discount, freight);
        List<PreviewItemVO> items = lines.stream()
                .map(l -> new PreviewItemVO(l.sku().getId(), l.product().getId(), l.product().getName(),
                        l.sku().getName(), l.sku().getImageUrl(), l.product().getProductType(),
                        l.product().getVirtualType(), l.sku().getPrice(), l.quantity(), l.subtotal()))
                .collect(Collectors.toList());
        return new OrderPreviewVO(goodsAmount, freight, discount, payAmount, items,
                couponService.availableCoupons(userId, goodsAmount));
    }

    // ------------------------------------------------------------------ 普通下单

    @Transactional
    public OrderDetailVO createOrder(Long userId, OrderCreateRequest req) {
        String idemKey = MallRedisKeys.idempotent(userId, req.requestId());
        Boolean first = redis.opsForValue().setIfAbsent(idemKey, "1", Duration.ofMinutes(5));
        if (!Boolean.TRUE.equals(first)) {
            throw new BusinessException(409, "请勿重复提交");
        }
        try {
            return doCreateOrder(userId, req);
        } catch (RuntimeException e) {
            // 事务回滚时释放幂等 token，允许用户修正后重试同一 requestId
            redis.delete(idemKey);
            throw e;
        }
    }

    private OrderDetailVO doCreateOrder(Long userId, OrderCreateRequest req) {
        LinkedHashMap<Long, Integer> merged = mergeItems(req.items());
        List<Line> lines = loadLines(merged);
        BigDecimal goodsAmount = sumSubtotal(lines);
        BigDecimal physicalAmount = sumPhysical(lines);
        boolean hasPhysical = physicalAmount.signum() > 0;

        MallAddress address = null;
        if (hasPhysical && req.addressId() == null) {
            throw new BusinessException(400, "实物商品需要选择收货地址");
        }
        if (req.addressId() != null) {
            address = addressService.getOwned(userId, req.addressId());
        }

        BigDecimal discount = BigDecimal.ZERO;
        if (req.couponId() != null) {
            MallCoupon coupon = couponService.requireUsable(userId, req.couponId());
            MallCouponTemplate tpl = couponService.getTemplate(coupon.getTemplateId());
            discount = MallAmountCalculator.couponDiscount(tpl, goodsAmount);
            if (discount.signum() <= 0) {
                throw new BusinessException(400, "优惠券不满足使用条件");
            }
        }
        BigDecimal freight = MallAmountCalculator.freight(physicalAmount, properties.getFreight());
        BigDecimal payAmount = MallAmountCalculator.payable(goodsAmount, discount, freight);

        LocalDateTime now = LocalDateTime.now();
        MallOrder order = new MallOrder();
        order.setOrderNo(MallNoGenerator.orderNo());
        order.setUserId(userId);
        order.setOrderType(OrderType.NORMAL.name());
        order.setStatus(OrderStatus.WAIT_PAY.name());
        order.setGoodsAmount(goodsAmount);
        order.setFreightAmount(freight);
        order.setDiscountAmount(discount);
        order.setPayAmount(payAmount);
        order.setCouponId(req.couponId());
        order.setExpireTime(now.plusMinutes(properties.getOrder().getNormalExpireMinutes()));
        order.setAddressSnapshot(address == null ? null : toJson(address));
        order.setRemark(req.remark());
        order.setVersion(0);
        orderMapper.insert(order);

        if (req.couponId() != null) {
            couponService.lockCoupon(userId, req.couponId(), order.getOrderNo());
        }

        createSubOrdersAndItems(order, lines);

        for (Line line : lines) {
            int updated = skuMapper.update(null, new LambdaUpdateWrapper<MallSku>()
                    .eq(MallSku::getId, line.sku().getId())
                    .eq(MallSku::getStatus, 1)
                    .ge(MallSku::getStock, line.quantity())
                    .setSql("stock = stock - " + line.quantity()));
            if (updated == 0) {
                throw new BusinessException(409, "库存不足：" + line.sku().getName());
            }
            addStockFlow(line.sku().getId(), null, StockBizType.NORMAL_DEDUCT, order.getOrderNo(), -line.quantity());
            cache.evict(MallRedisKeys.product(line.product().getId()));
        }

        addStatusLog(order.getOrderNo(), null, null, OrderStatus.WAIT_PAY.name(), "USER", "创建订单");
        outboxService.append(MallMqConstants.EXCHANGE, MallMqConstants.RK_ORDER_CLOSE_DELAY_30M,
                MallEvent.of(MallMqConstants.TYPE_ORDER_CLOSE, Map.of("orderNo", order.getOrderNo())));
        return buildDetail(order);
    }

    // ------------------------------------------------------------------ 取消 / 关单

    @Transactional
    public void cancelOrder(Long userId, String orderNo) {
        MallOrder order = requireOrder(orderNo);
        if (!userId.equals(order.getUserId())) {
            throw new BusinessException(403, "无权操作该订单");
        }
        if (OrderStatus.CANCELLED.name().equals(order.getStatus())) {
            return;
        }
        if (!OrderStatus.WAIT_PAY.name().equals(order.getStatus())) {
            throw new BusinessException(409, "订单状态不允许取消");
        }
        doClose(order, "用户取消");
    }

    /** 超时关单（MQ 延迟消息 / 定时兜底调用，幂等） */
    @Transactional
    public void closeIfUnpaid(String orderNo) {
        MallOrder order = orderMapper.selectOne(new LambdaQueryWrapper<MallOrder>().eq(MallOrder::getOrderNo, orderNo));
        if (order == null || !OrderStatus.WAIT_PAY.name().equals(order.getStatus())) {
            return;
        }
        doClose(order, "超时未支付自动关闭");
    }

    private void doClose(MallOrder order, String reason) {
        LocalDateTime now = LocalDateTime.now();
        int updated = orderMapper.update(null, new LambdaUpdateWrapper<MallOrder>()
                .eq(MallOrder::getId, order.getId())
                .eq(MallOrder::getStatus, OrderStatus.WAIT_PAY.name())
                .set(MallOrder::getStatus, OrderStatus.CANCELLED.name())
                .set(MallOrder::getCancelTime, now)
                .set(MallOrder::getCancelReason, reason)
                .setSql("version = version + 1"));
        if (updated == 0) {
            return;
        }
        subOrderMapper.update(null, new LambdaUpdateWrapper<MallSubOrder>()
                .eq(MallSubOrder::getOrderId, order.getId())
                .in(MallSubOrder::getStatus, "WAIT_SHIP", "WAIT_FULFILL")
                .set(MallSubOrder::getStatus, "CANCELLED"));
        if (OrderType.NORMAL.name().equals(order.getOrderType())) {
            List<MallOrderItem> items = listItemsByOrder(order.getId());
            for (MallOrderItem item : items) {
                restoreSkuStock(item.getSkuId(), item.getProductId(), item.getQuantity(),
                        StockBizType.NORMAL_RESTORE, order.getOrderNo());
            }
        } else if (OrderType.SECKILL.name().equals(order.getOrderType())) {
            restoreSeckillOrder(order);
        }
        paymentMapper.update(null, new LambdaUpdateWrapper<MallPayment>()
                .eq(MallPayment::getOrderNo, order.getOrderNo())
                .eq(MallPayment::getStatus, "WAIT_PAY")
                .set(MallPayment::getStatus, "CLOSED"));
        couponService.releaseCoupon(order.getCouponId(), order.getOrderNo());
        addStatusLog(order.getOrderNo(), null, OrderStatus.WAIT_PAY.name(), OrderStatus.CANCELLED.name(),
                "SYSTEM", reason);
    }

    /** 秒杀订单关闭：Lua 回补活动库存 + 回退已售 + 记录置 CANCELLED（幂等） */
    private void restoreSeckillOrder(MallOrder order) {
        MallSeckillRecord rec = seckillRecordMapper.selectOne(new LambdaQueryWrapper<MallSeckillRecord>()
                .eq(MallSeckillRecord::getOrderNo, order.getOrderNo()));
        if (rec == null) {
            log.warn("seckill record not found for order {}, skip stock restore", order.getOrderNo());
            return;
        }
        int qty = rec.getQuantity() == null ? 1 : rec.getQuantity();
        int updated = seckillRecordMapper.update(null, new LambdaUpdateWrapper<MallSeckillRecord>()
                .eq(MallSeckillRecord::getId, rec.getId())
                .eq(MallSeckillRecord::getStatus, "CREATED")
                .set(MallSeckillRecord::getStatus, "CANCELLED"));
        if (updated == 0) {
            return;
        }
        stockSupport.restore(rec.getItemId(), rec.getUserId(), qty);
        seckillItemMapper.update(null, new LambdaUpdateWrapper<MallSeckillItem>()
                .eq(MallSeckillItem::getId, rec.getItemId())
                .setSql("sold = GREATEST(sold - " + qty + ", 0)"));
        List<MallOrderItem> items = listItemsByOrder(order.getId());
        for (MallOrderItem item : items) {
            addStockFlow(item.getSkuId(), rec.getItemId(), StockBizType.SECKILL_RESTORE, order.getOrderNo(),
                    item.getQuantity());
            cache.evict(MallRedisKeys.product(item.getProductId()));
        }
    }

    // ------------------------------------------------------------------ 发货 / 收货 / 完成

    @Transactional
    public void ship(String subOrderNo, String trackingNo) {
        MallSubOrder sub = requireSubOrder(subOrderNo);
        if (!"PHYSICAL".equals(sub.getSubType()) || !"WAIT_SHIP".equals(sub.getStatus())) {
            throw new BusinessException(409, "子订单当前状态不允许发货");
        }
        int updated = subOrderMapper.update(null, new LambdaUpdateWrapper<MallSubOrder>()
                .eq(MallSubOrder::getId, sub.getId())
                .eq(MallSubOrder::getStatus, "WAIT_SHIP")
                .set(MallSubOrder::getStatus, "SHIPPED")
                .set(MallSubOrder::getTrackingNo, trackingNo)
                .set(MallSubOrder::getShippedAt, LocalDateTime.now()));
        if (updated == 0) {
            throw new BusinessException(409, "子订单状态已变化，请刷新后重试");
        }
        addStatusLog(sub.getOrderNo(), sub.getSubOrderNo(), "WAIT_SHIP", "SHIPPED", "ADMIN", "发货");
    }

    @Transactional
    public void confirmReceive(Long userId, String subOrderNo) {
        MallSubOrder sub = requireSubOrder(subOrderNo);
        if (!userId.equals(sub.getUserId())) {
            throw new BusinessException(403, "无权操作该订单");
        }
        if (!"PHYSICAL".equals(sub.getSubType())) {
            throw new BusinessException(400, "虚拟商品无需确认收货");
        }
        if ("COMPLETED".equals(sub.getStatus())) {
            return;
        }
        if (!"SHIPPED".equals(sub.getStatus())) {
            throw new BusinessException(409, "子订单当前状态不允许确认收货");
        }
        int updated = subOrderMapper.update(null, new LambdaUpdateWrapper<MallSubOrder>()
                .eq(MallSubOrder::getId, sub.getId())
                .eq(MallSubOrder::getStatus, "SHIPPED")
                .set(MallSubOrder::getStatus, "COMPLETED")
                .set(MallSubOrder::getReceivedAt, LocalDateTime.now()));
        if (updated == 0) {
            throw new BusinessException(409, "子订单状态已变化，请刷新后重试");
        }
        addStatusLog(sub.getOrderNo(), sub.getSubOrderNo(), "SHIPPED", "COMPLETED", "USER", "确认收货");
        tryCompleteOrder(sub.getOrderNo());
    }

    /** 所有子单进入终态后推进主单：全部退款 -> REFUNDED，否则 -> COMPLETED */
    @Transactional
    public void tryCompleteOrder(String orderNo) {
        List<MallSubOrder> subs = subOrderMapper.selectList(new LambdaQueryWrapper<MallSubOrder>()
                .eq(MallSubOrder::getOrderNo, orderNo));
        if (subs.isEmpty()) {
            return;
        }
        boolean allTerminal = subs.stream().allMatch(s ->
                "COMPLETED".equals(s.getStatus()) || "FULFILLED".equals(s.getStatus())
                        || "REFUNDED".equals(s.getStatus()) || "CANCELLED".equals(s.getStatus()));
        if (!allTerminal) {
            return;
        }
        boolean allRefunded = subs.stream().allMatch(s -> "REFUNDED".equals(s.getStatus()));
        MallOrder order = orderMapper.selectOne(new LambdaQueryWrapper<MallOrder>().eq(MallOrder::getOrderNo, orderNo));
        if (order == null || !OrderStatus.PAID.name().equals(order.getStatus())) {
            return;
        }
        String target = allRefunded ? OrderStatus.REFUNDED.name() : OrderStatus.COMPLETED.name();
        int updated = orderMapper.update(null, new LambdaUpdateWrapper<MallOrder>()
                .eq(MallOrder::getId, order.getId())
                .eq(MallOrder::getStatus, OrderStatus.PAID.name())
                .set(MallOrder::getStatus, target)
                .setSql("version = version + 1"));
        if (updated == 0) {
            return;
        }
        addStatusLog(orderNo, null, OrderStatus.PAID.name(), target, "SYSTEM", "子订单全部履约完成");
        if (allRefunded) {
            couponService.releaseCoupon(order.getCouponId(), orderNo);
        }
    }

    // ------------------------------------------------------------------ 查询

    public PageVO<MallOrder> listOrders(Long userId, String status, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.max(1, Math.min(size, 100));
        LambdaQueryWrapper<MallOrder> qw = new LambdaQueryWrapper<>();
        qw.eq(MallOrder::getUserId, userId);
        if (status != null && !status.isBlank()) {
            qw.eq(MallOrder::getStatus, status);
        }
        qw.orderByDesc(MallOrder::getId);
        Page<MallOrder> p = orderMapper.selectPage(new Page<>(safePage, safeSize), qw);
        return new PageVO<>(p.getRecords(), p.getTotal(), safePage, safeSize);
    }

    public OrderDetailVO detail(Long userId, String orderNo) {
        MallOrder order = requireOrder(orderNo);
        if (!userId.equals(order.getUserId())) {
            throw new BusinessException(403, "无权访问该订单");
        }
        return buildDetail(order);
    }

    public PageVO<MallOrder> adminListOrders(String status, String keyword, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.max(1, Math.min(size, 100));
        LambdaQueryWrapper<MallOrder> qw = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            qw.eq(MallOrder::getStatus, status);
        }
        if (keyword != null && !keyword.isBlank()) {
            qw.like(MallOrder::getOrderNo, keyword.trim());
        }
        qw.orderByDesc(MallOrder::getId);
        Page<MallOrder> p = orderMapper.selectPage(new Page<>(safePage, safeSize), qw);
        return new PageVO<>(p.getRecords(), p.getTotal(), safePage, safeSize);
    }

    public OrderDetailVO adminDetail(String orderNo) {
        return buildDetail(requireOrder(orderNo));
    }

    public OrderDetailVO buildDetail(MallOrder order) {
        List<MallSubOrder> subs = subOrderMapper.selectList(new LambdaQueryWrapper<MallSubOrder>()
                .eq(MallSubOrder::getOrderId, order.getId()).orderByAsc(MallSubOrder::getId));
        List<MallOrderItem> items = listItemsByOrder(order.getId());
        List<MallPayment> payments = paymentMapper.selectList(new LambdaQueryWrapper<MallPayment>()
                .eq(MallPayment::getOrderNo, order.getOrderNo()).orderByDesc(MallPayment::getId).last("LIMIT 1"));
        List<MallRefund> refunds = refundMapper.selectList(new LambdaQueryWrapper<MallRefund>()
                .eq(MallRefund::getOrderNo, order.getOrderNo()).orderByDesc(MallRefund::getId));
        return new OrderDetailVO(order, subs, items, payments.isEmpty() ? null : payments.get(0), refunds);
    }

    // ------------------------------------------------------------------ 内部工具

    private void createSubOrdersAndItems(MallOrder order, List<Line> lines) {
        Map<String, List<Line>> groups = lines.stream().collect(Collectors.groupingBy(
                l -> l.product().getProductType(), LinkedHashMap::new, Collectors.toList()));
        for (Map.Entry<String, List<Line>> entry : groups.entrySet()) {
            String productType = entry.getKey();
            List<Line> groupLines = entry.getValue();
            BigDecimal amount = groupLines.stream().map(Line::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
            boolean physical = "PHYSICAL".equals(productType);
            MallSubOrder sub = new MallSubOrder();
            sub.setSubOrderNo(MallNoGenerator.subOrderNo());
            sub.setOrderId(order.getId());
            sub.setOrderNo(order.getOrderNo());
            sub.setUserId(order.getUserId());
            sub.setSubType(physical ? "PHYSICAL" : "VIRTUAL");
            sub.setStatus(physical ? "WAIT_SHIP" : "WAIT_FULFILL");
            sub.setAmount(amount.setScale(2, RoundingMode.HALF_UP));
            sub.setFreightAmount(physical ? order.getFreightAmount() : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            subOrderMapper.insert(sub);
            for (Line line : groupLines) {
                MallOrderItem item = new MallOrderItem();
                item.setOrderId(order.getId());
                item.setSubOrderId(sub.getId());
                item.setProductId(line.product().getId());
                item.setSkuId(line.sku().getId());
                item.setProductName(line.product().getName());
                item.setSkuName(line.sku().getName());
                item.setProductType(productType);
                item.setVirtualType(line.product().getVirtualType());
                item.setImageUrl(line.sku().getImageUrl());
                item.setPrice(line.sku().getPrice());
                item.setQuantity(line.quantity());
                item.setSubtotal(line.subtotal());
                orderItemMapper.insert(item);
            }
        }
    }

    private void restoreSkuStock(Long skuId, Long productId, int qty, StockBizType bizType, String bizNo) {
        skuMapper.update(null, new LambdaUpdateWrapper<MallSku>()
                .eq(MallSku::getId, skuId).setSql("stock = stock + " + qty));
        addStockFlow(skuId, null, bizType, bizNo, qty);
        if (productId != null) {
            cache.evict(MallRedisKeys.product(productId));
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

    private void addStatusLog(String orderNo, String subOrderNo, String from, String to, String operator, String remark) {
        MallOrderStatusLog logRow = new MallOrderStatusLog();
        logRow.setOrderNo(orderNo);
        logRow.setSubOrderNo(subOrderNo);
        logRow.setFromStatus(from);
        logRow.setToStatus(to);
        logRow.setOperator(operator);
        logRow.setRemark(remark);
        statusLogMapper.insert(logRow);
    }

    private LinkedHashMap<Long, Integer> mergeItems(List<OrderItemRequest> items) {
        LinkedHashMap<Long, Integer> merged = new LinkedHashMap<>();
        for (OrderItemRequest item : items) {
            int total = merged.getOrDefault(item.skuId(), 0) + item.quantity();
            if (total > 99) {
                throw new BusinessException(400, "单件商品最多购买 99 件");
            }
            merged.put(item.skuId(), total);
        }
        return merged;
    }

    private List<Line> loadLines(LinkedHashMap<Long, Integer> merged) {
        List<Long> skuIds = new ArrayList<>(merged.keySet());
        Map<Long, MallSku> skuMap = skuMapper.selectBatchIds(skuIds).stream()
                .collect(Collectors.toMap(MallSku::getId, Function.identity()));
        List<Long> productIds = skuMap.values().stream().map(MallSku::getProductId).distinct().collect(Collectors.toList());
        Map<Long, MallProduct> productMap = productIds.isEmpty() ? Map.of()
                : productMapper.selectBatchIds(productIds).stream()
                        .collect(Collectors.toMap(MallProduct::getId, Function.identity()));
        List<Line> lines = new ArrayList<>();
        for (Map.Entry<Long, Integer> entry : merged.entrySet()) {
            MallSku sku = skuMap.get(entry.getKey());
            if (sku == null || sku.getStatus() == null || sku.getStatus() != 1) {
                throw new BusinessException(404, "商品规格不存在或已下架");
            }
            MallProduct product = productMap.get(sku.getProductId());
            if (product == null || product.getStatus() == null || product.getStatus() != 1) {
                throw new BusinessException(400, "商品已下架：" + sku.getName());
            }
            int qty = entry.getValue();
            if ("VIRTUAL".equals(product.getProductType()) && qty > 1) {
                throw new BusinessException(400, "虚拟商品每单限购 1 件");
            }
            if (sku.getStock() == null || sku.getStock() < qty) {
                throw new BusinessException(409, "库存不足：" + sku.getName());
            }
            BigDecimal subtotal = sku.getPrice().multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP);
            lines.add(new Line(sku, product, qty, subtotal));
        }
        return lines;
    }

    private BigDecimal sumSubtotal(List<Line> lines) {
        return lines.stream().map(Line::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal sumPhysical(List<Line> lines) {
        return lines.stream().filter(l -> "PHYSICAL".equals(l.product().getProductType()))
                .map(Line::subtotal).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private List<MallOrderItem> listItemsByOrder(Long orderId) {
        return orderItemMapper.selectList(new LambdaQueryWrapper<MallOrderItem>()
                .eq(MallOrderItem::getOrderId, orderId).orderByAsc(MallOrderItem::getId));
    }

    private MallOrder requireOrder(String orderNo) {
        MallOrder order = orderMapper.selectOne(new LambdaQueryWrapper<MallOrder>().eq(MallOrder::getOrderNo, orderNo));
        if (order == null) {
            throw new BusinessException(404, "订单不存在");
        }
        return order;
    }

    private MallSubOrder requireSubOrder(String subOrderNo) {
        MallSubOrder sub = subOrderMapper.selectOne(new LambdaQueryWrapper<MallSubOrder>()
                .eq(MallSubOrder::getSubOrderNo, subOrderNo));
        if (sub == null) {
            throw new BusinessException(404, "子订单不存在");
        }
        return sub;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            log.warn("serialize address snapshot failed", e);
            return null;
        }
    }

    private record Line(MallSku sku, MallProduct product, int quantity, BigDecimal subtotal) {
    }
}
