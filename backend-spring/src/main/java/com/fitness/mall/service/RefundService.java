package com.fitness.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fitness.common.BusinessException;
import com.fitness.common.PageVO;
import com.fitness.mall.config.MallRedisKeys;
import com.fitness.mall.entity.MallEntitlement;
import com.fitness.mall.entity.MallOrder;
import com.fitness.mall.entity.MallOrderItem;
import com.fitness.mall.entity.MallPayment;
import com.fitness.mall.entity.MallRefund;
import com.fitness.mall.entity.MallSeckillItem;
import com.fitness.mall.entity.MallSeckillRecord;
import com.fitness.mall.entity.MallSku;
import com.fitness.mall.entity.MallStockFlow;
import com.fitness.mall.entity.MallSubOrder;
import com.fitness.mall.enums.PaymentChannel;
import com.fitness.mall.enums.RefundStatus;
import com.fitness.mall.enums.StockBizType;
import com.fitness.mall.mapper.MallEntitlementMapper;
import com.fitness.mall.mapper.MallOrderItemMapper;
import com.fitness.mall.mapper.MallOrderMapper;
import com.fitness.mall.mapper.MallPaymentMapper;
import com.fitness.mall.mapper.MallRefundMapper;
import com.fitness.mall.mapper.MallSeckillItemMapper;
import com.fitness.mall.mapper.MallSeckillRecordMapper;
import com.fitness.mall.mapper.MallSkuMapper;
import com.fitness.mall.mapper.MallStockFlowMapper;
import com.fitness.mall.mapper.MallSubOrderMapper;
import com.fitness.mall.pay.PaymentProvider;
import com.fitness.mall.pay.PaymentProviderRegistry;
import com.fitness.mall.support.MallCache;
import com.fitness.mall.support.MallNoGenerator;
import com.fitness.mall.support.SeckillStockSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 退款售后（按子单）：申请 -> 审核通过 -> 渠道退款 -> 回滚库存/权益/优惠券。
 */
@Service
public class RefundService {

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);

    private final MallRefundMapper refundMapper;
    private final MallOrderMapper orderMapper;
    private final MallSeckillRecordMapper seckillRecordMapper;
    private final MallSeckillItemMapper seckillItemMapper;
    private final MallSubOrderMapper subOrderMapper;
    private final MallOrderItemMapper orderItemMapper;
    private final MallPaymentMapper paymentMapper;
    private final MallSkuMapper skuMapper;
    private final MallStockFlowMapper stockFlowMapper;
    private final MallEntitlementMapper entitlementMapper;
    private final OrderService orderService;
    private final PaymentProviderRegistry providerRegistry;
    private final MallCache cache;
    private final SeckillStockSupport stockSupport;

    public RefundService(MallRefundMapper refundMapper, MallOrderMapper orderMapper,
                         MallSeckillRecordMapper seckillRecordMapper, MallSeckillItemMapper seckillItemMapper,
                         MallSubOrderMapper subOrderMapper,
                         MallOrderItemMapper orderItemMapper, MallPaymentMapper paymentMapper,
                         MallSkuMapper skuMapper, MallStockFlowMapper stockFlowMapper,
                         MallEntitlementMapper entitlementMapper, OrderService orderService,
                         PaymentProviderRegistry providerRegistry, MallCache cache,
                         SeckillStockSupport stockSupport) {
        this.refundMapper = refundMapper;
        this.orderMapper = orderMapper;
        this.seckillRecordMapper = seckillRecordMapper;
        this.seckillItemMapper = seckillItemMapper;
        this.subOrderMapper = subOrderMapper;
        this.orderItemMapper = orderItemMapper;
        this.paymentMapper = paymentMapper;
        this.skuMapper = skuMapper;
        this.stockFlowMapper = stockFlowMapper;
        this.entitlementMapper = entitlementMapper;
        this.orderService = orderService;
        this.providerRegistry = providerRegistry;
        this.cache = cache;
        this.stockSupport = stockSupport;
    }

    @Transactional
    public MallRefund apply(Long userId, String subOrderNo, String reason) {
        MallSubOrder sub = requireSubOrder(subOrderNo);
        if (!userId.equals(sub.getUserId())) {
            throw new BusinessException(403, "无权操作该订单");
        }
        if (!"WAIT_SHIP".equals(sub.getStatus()) && !"WAIT_FULFILL".equals(sub.getStatus())) {
            throw new BusinessException(409, "当前状态不支持退款（仅未发货实物或未发放虚拟商品可退）");
        }
        Long active = refundMapper.selectCount(new LambdaQueryWrapper<MallRefund>()
                .eq(MallRefund::getSubOrderId, sub.getId())
                .in(MallRefund::getStatus, RefundStatus.APPLIED.name(), RefundStatus.APPROVED.name(),
                        RefundStatus.REFUNDING.name()));
        if (active != null && active > 0) {
            throw new BusinessException(409, "该子订单已有退款申请在处理中");
        }
        MallRefund r = new MallRefund();
        r.setRefundNo(MallNoGenerator.refundNo());
        r.setOrderId(sub.getOrderId());
        r.setOrderNo(sub.getOrderNo());
        r.setSubOrderId(sub.getId());
        r.setSubOrderNo(sub.getSubOrderNo());
        r.setUserId(userId);
        r.setAmount(sub.getAmount());
        r.setReason(reason);
        r.setStatus(RefundStatus.APPLIED.name());
        refundMapper.insert(r);
        return r;
    }

    @Transactional
    public void approve(String refundNo) {
        MallRefund refund = requireRefund(refundNo);
        int updated = refundMapper.update(null, new LambdaUpdateWrapper<MallRefund>()
                .eq(MallRefund::getId, refund.getId())
                .eq(MallRefund::getStatus, RefundStatus.APPLIED.name())
                .set(MallRefund::getStatus, RefundStatus.APPROVED.name()));
        if (updated == 0) {
            throw new BusinessException(409, "退款单状态不允许审核");
        }
        MallSubOrder sub = subOrderMapper.selectById(refund.getSubOrderId());
        if (sub == null) {
            throw new BusinessException(404, "子订单不存在");
        }
        int subUpdated = subOrderMapper.update(null, new LambdaUpdateWrapper<MallSubOrder>()
                .eq(MallSubOrder::getId, sub.getId())
                .in(MallSubOrder::getStatus, "WAIT_SHIP", "WAIT_FULFILL")
                .set(MallSubOrder::getStatus, RefundStatus.REFUNDING.name()));
        if (subUpdated == 0) {
            throw new BusinessException(409, "子订单状态已变化，无法退款");
        }
        refundMapper.update(null, new LambdaUpdateWrapper<MallRefund>()
                .eq(MallRefund::getId, refund.getId())
                .set(MallRefund::getStatus, RefundStatus.REFUNDING.name()));

        MallPayment payment = paymentMapper.selectOne(new LambdaQueryWrapper<MallPayment>()
                .eq(MallPayment::getOrderNo, refund.getOrderNo())
                .eq(MallPayment::getStatus, "SUCCESS")
                .orderByDesc(MallPayment::getId).last("LIMIT 1"));
        if (payment == null) {
            throw new BusinessException(409, "未找到成功的支付单，无法退款");
        }
        PaymentProvider provider = providerRegistry.get(PaymentChannel.valueOf(payment.getChannel()));
        String channelRefundId = provider.refund(refund, payment);

        LocalDateTime now = LocalDateTime.now();
        refundMapper.update(null, new LambdaUpdateWrapper<MallRefund>()
                .eq(MallRefund::getId, refund.getId())
                .eq(MallRefund::getStatus, RefundStatus.REFUNDING.name())
                .set(MallRefund::getStatus, RefundStatus.SUCCESS.name())
                .set(MallRefund::getChannelRefundId, channelRefundId)
                .set(MallRefund::getRefundedAt, now));
        subOrderMapper.update(null, new LambdaUpdateWrapper<MallSubOrder>()
                .eq(MallSubOrder::getId, sub.getId())
                .eq(MallSubOrder::getStatus, RefundStatus.REFUNDING.name())
                .set(MallSubOrder::getStatus, "REFUNDED"));

        MallOrder order = orderMapper.selectById(refund.getOrderId());
        boolean seckill = order != null && "SECKILL".equals(order.getOrderType());
        List<MallOrderItem> items = orderItemMapper.selectList(new LambdaQueryWrapper<MallOrderItem>()
                .eq(MallOrderItem::getSubOrderId, sub.getId()));
        if (seckill) {
            restoreSeckillStock(refund, items);
        } else if ("PHYSICAL".equals(sub.getSubType())) {
            for (MallOrderItem item : items) {
                skuMapper.update(null, new LambdaUpdateWrapper<MallSku>()
                        .eq(MallSku::getId, item.getSkuId()).setSql("stock = stock + " + item.getQuantity()));
                MallStockFlow flow = new MallStockFlow();
                flow.setSkuId(item.getSkuId());
                flow.setBizType(StockBizType.REFUND_RESTORE.name());
                flow.setBizNo(refund.getRefundNo());
                flow.setChangeQty(item.getQuantity());
                stockFlowMapper.insert(flow);
                cache.evict(MallRedisKeys.product(item.getProductId()));
            }
        }
        if (!"PHYSICAL".equals(sub.getSubType())) {
            entitlementMapper.update(null, new LambdaUpdateWrapper<MallEntitlement>()
                    .eq(MallEntitlement::getSubOrderNo, sub.getSubOrderNo())
                    .eq(MallEntitlement::getStatus, "ACTIVE")
                    .set(MallEntitlement::getStatus, "REVOKED"));
        }
        orderService.tryCompleteOrder(refund.getOrderNo());
    }

    /** 秒杀订单退款：Lua 回补活动库存 + 回退已售 + 流水 */
    private void restoreSeckillStock(MallRefund refund, List<MallOrderItem> items) {
        MallSeckillRecord rec = seckillRecordMapper.selectOne(new LambdaQueryWrapper<MallSeckillRecord>()
                .eq(MallSeckillRecord::getOrderNo, refund.getOrderNo()));
        if (rec == null) {
            log.warn("seckill record not found for refund {}, skip stock restore", refund.getRefundNo());
            return;
        }
        int qty = items.stream().mapToInt(MallOrderItem::getQuantity).sum();
        if (qty <= 0) {
            qty = rec.getQuantity() == null ? 1 : rec.getQuantity();
        }
        stockSupport.restore(rec.getItemId(), rec.getUserId(), qty);
        seckillItemMapper.update(null, new LambdaUpdateWrapper<MallSeckillItem>()
                .eq(MallSeckillItem::getId, rec.getItemId())
                .setSql("sold = GREATEST(sold - " + qty + ", 0)"));
        for (MallOrderItem item : items) {
            MallStockFlow flow = new MallStockFlow();
            flow.setSkuId(item.getSkuId());
            flow.setItemId(rec.getItemId());
            flow.setBizType(StockBizType.REFUND_RESTORE.name());
            flow.setBizNo(refund.getRefundNo());
            flow.setChangeQty(item.getQuantity());
            stockFlowMapper.insert(flow);
            cache.evict(MallRedisKeys.product(item.getProductId()));
        }
    }

    public void reject(String refundNo, String reason) {
        MallRefund refund = requireRefund(refundNo);
        int updated = refundMapper.update(null, new LambdaUpdateWrapper<MallRefund>()
                .eq(MallRefund::getId, refund.getId())
                .eq(MallRefund::getStatus, RefundStatus.APPLIED.name())
                .set(MallRefund::getStatus, RefundStatus.REJECTED.name())
                .set(MallRefund::getRejectReason, reason));
        if (updated == 0) {
            throw new BusinessException(409, "退款单状态不允许驳回");
        }
    }

    public PageVO<MallRefund> adminList(String status, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.max(1, Math.min(size, 100));
        LambdaQueryWrapper<MallRefund> qw = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            qw.eq(MallRefund::getStatus, status);
        }
        qw.orderByDesc(MallRefund::getId);
        Page<MallRefund> p = refundMapper.selectPage(new Page<>(safePage, safeSize), qw);
        return new PageVO<>(p.getRecords(), p.getTotal(), safePage, safeSize);
    }

    private MallRefund requireRefund(String refundNo) {
        MallRefund r = refundMapper.selectOne(new LambdaQueryWrapper<MallRefund>()
                .eq(MallRefund::getRefundNo, refundNo));
        if (r == null) {
            throw new BusinessException(404, "退款单不存在");
        }
        return r;
    }

    private MallSubOrder requireSubOrder(String subOrderNo) {
        MallSubOrder sub = subOrderMapper.selectOne(new LambdaQueryWrapper<MallSubOrder>()
                .eq(MallSubOrder::getSubOrderNo, subOrderNo));
        if (sub == null) {
            throw new BusinessException(404, "子订单不存在");
        }
        return sub;
    }
}
