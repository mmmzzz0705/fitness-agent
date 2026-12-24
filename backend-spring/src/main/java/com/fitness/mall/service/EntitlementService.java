package com.fitness.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fitness.mall.entity.MallEntitlement;
import com.fitness.mall.entity.MallOrderItem;
import com.fitness.mall.entity.MallProduct;
import com.fitness.mall.entity.MallSubOrder;
import com.fitness.mall.mapper.MallEntitlementMapper;
import com.fitness.mall.mapper.MallOrderItemMapper;
import com.fitness.mall.mapper.MallProductMapper;
import com.fitness.mall.mapper.MallSubOrderMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 虚拟权益发放：支付成功后按虚拟子单幂等发放（会员顺延、课程/计划买断）。
 */
@Service
public class EntitlementService {

    private static final Logger log = LoggerFactory.getLogger(EntitlementService.class);

    private final MallSubOrderMapper subOrderMapper;
    private final MallOrderItemMapper orderItemMapper;
    private final MallEntitlementMapper entitlementMapper;
    private final MallProductMapper productMapper;
    private final OrderService orderService;

    public EntitlementService(MallSubOrderMapper subOrderMapper, MallOrderItemMapper orderItemMapper,
                              MallEntitlementMapper entitlementMapper, MallProductMapper productMapper,
                              OrderService orderService) {
        this.subOrderMapper = subOrderMapper;
        this.orderItemMapper = orderItemMapper;
        this.entitlementMapper = entitlementMapper;
        this.productMapper = productMapper;
        this.orderService = orderService;
    }

    @Transactional
    public void grantForOrder(String orderNo) {
        List<MallSubOrder> subs = subOrderMapper.selectList(new LambdaQueryWrapper<MallSubOrder>()
                .eq(MallSubOrder::getOrderNo, orderNo).eq(MallSubOrder::getSubType, "VIRTUAL"));
        for (MallSubOrder sub : subs) {
            if (!"WAIT_FULFILL".equals(sub.getStatus())) {
                continue;
            }
            int updated = subOrderMapper.update(null, new LambdaUpdateWrapper<MallSubOrder>()
                    .eq(MallSubOrder::getId, sub.getId())
                    .eq(MallSubOrder::getStatus, "WAIT_FULFILL")
                    .set(MallSubOrder::getStatus, "FULFILLED")
                    .set(MallSubOrder::getFulfilledAt, LocalDateTime.now()));
            if (updated == 0) {
                continue;
            }
            List<MallOrderItem> items = orderItemMapper.selectList(new LambdaQueryWrapper<MallOrderItem>()
                    .eq(MallOrderItem::getSubOrderId, sub.getId()));
            for (MallOrderItem item : items) {
                grantItem(sub, item);
            }
            orderService.tryCompleteOrder(orderNo);
        }
    }

    private void grantItem(MallSubOrder sub, MallOrderItem item) {
        MallProduct product = productMapper.selectById(item.getProductId());
        String type = product == null || product.getVirtualType() == null
                ? item.getVirtualType() : product.getVirtualType();
        LocalDateTime expireAt = null;
        if ("MEMBERSHIP".equals(type)) {
            int days = product == null || product.getMembershipDays() == null ? 30 : product.getMembershipDays();
            LocalDateTime now = LocalDateTime.now();
            List<MallEntitlement> existing = entitlementMapper.selectList(new LambdaQueryWrapper<MallEntitlement>()
                    .eq(MallEntitlement::getUserId, sub.getUserId())
                    .eq(MallEntitlement::getEntitlementType, "MEMBERSHIP")
                    .eq(MallEntitlement::getStatus, "ACTIVE")
                    .gt(MallEntitlement::getExpireAt, now)
                    .orderByDesc(MallEntitlement::getExpireAt).last("LIMIT 1"));
            LocalDateTime base = existing.isEmpty() || existing.get(0).getExpireAt() == null
                    ? now : existing.get(0).getExpireAt();
            expireAt = base.plusDays(days);
        }
        MallEntitlement e = new MallEntitlement();
        e.setUserId(sub.getUserId());
        e.setProductId(item.getProductId());
        e.setSkuId(item.getSkuId());
        e.setOrderNo(sub.getOrderNo());
        e.setSubOrderNo(sub.getSubOrderNo());
        e.setEntitlementType(type);
        e.setExpireAt(expireAt);
        e.setStatus("ACTIVE");
        try {
            entitlementMapper.insert(e);
        } catch (DuplicateKeyException ex) {
            log.info("entitlement already granted: subOrderNo={} productId={}", sub.getSubOrderNo(), item.getProductId());
        }
    }

    public List<MallEntitlement> listMine(Long userId) {
        return entitlementMapper.selectList(new LambdaQueryWrapper<MallEntitlement>()
                .eq(MallEntitlement::getUserId, userId).orderByDesc(MallEntitlement::getId));
    }
}
