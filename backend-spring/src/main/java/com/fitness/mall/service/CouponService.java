package com.fitness.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fitness.common.BusinessException;
import com.fitness.mall.dto.CouponTemplateRequest;
import com.fitness.mall.dto.CouponVO;
import com.fitness.mall.entity.MallCoupon;
import com.fitness.mall.entity.MallCouponTemplate;
import com.fitness.mall.mapper.MallCouponMapper;
import com.fitness.mall.mapper.MallCouponTemplateMapper;
import com.fitness.mall.support.MallAmountCalculator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CouponService {

    private final MallCouponTemplateMapper templateMapper;
    private final MallCouponMapper couponMapper;

    public CouponService(MallCouponTemplateMapper templateMapper, MallCouponMapper couponMapper) {
        this.templateMapper = templateMapper;
        this.couponMapper = couponMapper;
    }

    // ------------------------------------------------------------------ 模板（管理端）

    public List<MallCouponTemplate> listTemplates() {
        return templateMapper.selectList(new LambdaQueryWrapper<MallCouponTemplate>()
                .orderByDesc(MallCouponTemplate::getId));
    }

    public MallCouponTemplate createTemplate(CouponTemplateRequest req) {
        validateTemplate(req);
        MallCouponTemplate t = new MallCouponTemplate();
        applyTemplate(t, req);
        t.setClaimed(0);
        templateMapper.insert(t);
        return t;
    }

    public MallCouponTemplate updateTemplate(Long id, CouponTemplateRequest req) {
        MallCouponTemplate t = templateMapper.selectById(id);
        if (t == null) {
            throw new BusinessException(404, "优惠券模板不存在");
        }
        validateTemplate(req);
        applyTemplate(t, req);
        templateMapper.updateById(t);
        return t;
    }

    private void validateTemplate(CouponTemplateRequest req) {
        String type = req.type();
        if (!"FULL_REDUCTION".equals(type) && !"NO_THRESHOLD".equals(type) && !"DISCOUNT".equals(type)) {
            throw new BusinessException(400, "优惠券类型不合法");
        }
        if ("DISCOUNT".equals(type)) {
            if (req.discountRate() == null || req.discountRate().signum() <= 0 || req.discountRate().compareTo(BigDecimal.ONE) >= 0) {
                throw new BusinessException(400, "折扣率需在 0~1 之间（如 0.85 表示 85 折）");
            }
        } else if (req.discountAmount() == null || req.discountAmount().signum() <= 0) {
            throw new BusinessException(400, "减免金额必须大于 0");
        }
        if (req.endTime().isBefore(req.startTime())) {
            throw new BusinessException(400, "结束时间不能早于开始时间");
        }
    }

    private void applyTemplate(MallCouponTemplate t, CouponTemplateRequest req) {
        t.setName(req.name().trim());
        t.setType(req.type());
        t.setThresholdAmount(req.thresholdAmount() == null ? BigDecimal.ZERO : req.thresholdAmount());
        t.setDiscountAmount("DISCOUNT".equals(req.type()) ? null : req.discountAmount());
        t.setDiscountRate("DISCOUNT".equals(req.type()) ? req.discountRate() : null);
        t.setMaxDiscount("DISCOUNT".equals(req.type()) ? req.maxDiscount() : null);
        t.setTotal(req.total() == null ? 0 : req.total());
        t.setPerUserLimit(req.perUserLimit() == null ? 1 : req.perUserLimit());
        t.setValidDays(req.validDays() == null ? 7 : req.validDays());
        t.setStartTime(req.startTime());
        t.setEndTime(req.endTime());
        t.setStatus(req.status() == null ? 1 : req.status());
    }

    // ------------------------------------------------------------------ 用户端

    @Transactional
    public CouponVO claim(Long userId, Long templateId) {
        MallCouponTemplate t = templateMapper.selectById(templateId);
        if (t == null || t.getStatus() == null || t.getStatus() != 1) {
            throw new BusinessException(404, "优惠券不存在或已停用");
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(t.getStartTime()) || now.isAfter(t.getEndTime())) {
            throw new BusinessException(400, "不在领取时间内");
        }
        Long mine = couponMapper.selectCount(new LambdaQueryWrapper<MallCoupon>()
                .eq(MallCoupon::getUserId, userId).eq(MallCoupon::getTemplateId, templateId));
        if (mine != null && mine >= t.getPerUserLimit()) {
            throw new BusinessException(409, "已达领取上限");
        }
        int updated = templateMapper.update(null, new LambdaUpdateWrapper<MallCouponTemplate>()
                .eq(MallCouponTemplate::getId, templateId)
                .eq(MallCouponTemplate::getStatus, 1)
                .and(w -> w.eq(MallCouponTemplate::getTotal, 0).or().apply("claimed < total"))
                .setSql("claimed = claimed + 1"));
        if (updated == 0) {
            throw new BusinessException(409, "优惠券已抢光");
        }
        MallCoupon c = new MallCoupon();
        c.setTemplateId(templateId);
        c.setUserId(userId);
        c.setStatus("UNUSED");
        c.setExpireTime(now.plusDays(t.getValidDays()));
        couponMapper.insert(c);
        return toVO(c, t, null);
    }

    public List<CouponVO> myCoupons(Long userId, String status) {
        List<MallCoupon> coupons = couponMapper.selectList(new LambdaQueryWrapper<MallCoupon>()
                .eq(MallCoupon::getUserId, userId).orderByDesc(MallCoupon::getId));
        if (coupons.isEmpty()) {
            return List.of();
        }
        LocalDateTime now = LocalDateTime.now();
        Map<Long, MallCouponTemplate> tplMap = templateMapper.selectBatchIds(
                        coupons.stream().map(MallCoupon::getTemplateId).distinct().collect(Collectors.toList()))
                .stream().collect(Collectors.toMap(MallCouponTemplate::getId, Function.identity()));
        List<CouponVO> result = new ArrayList<>();
        for (MallCoupon c : coupons) {
            if ("UNUSED".equals(c.getStatus()) && c.getExpireTime() != null && c.getExpireTime().isBefore(now)) {
                c.setStatus("EXPIRED");
                couponMapper.update(null, new LambdaUpdateWrapper<MallCoupon>()
                        .eq(MallCoupon::getId, c.getId()).eq(MallCoupon::getStatus, "UNUSED")
                        .set(MallCoupon::getStatus, "EXPIRED"));
            }
            if (status != null && !status.isBlank() && !status.equals(c.getStatus())) {
                continue;
            }
            result.add(toVO(c, tplMap.get(c.getTemplateId()), null));
        }
        return result;
    }

    public List<CouponVO> availableCoupons(Long userId, BigDecimal goodsAmount) {
        List<MallCoupon> coupons = couponMapper.selectList(new LambdaQueryWrapper<MallCoupon>()
                .eq(MallCoupon::getUserId, userId).eq(MallCoupon::getStatus, "UNUSED")
                .gt(MallCoupon::getExpireTime, LocalDateTime.now()));
        if (coupons.isEmpty()) {
            return List.of();
        }
        Map<Long, MallCouponTemplate> tplMap = templateMapper.selectBatchIds(
                        coupons.stream().map(MallCoupon::getTemplateId).distinct().collect(Collectors.toList()))
                .stream().collect(Collectors.toMap(MallCouponTemplate::getId, Function.identity()));
        List<CouponVO> result = new ArrayList<>();
        for (MallCoupon c : coupons) {
            MallCouponTemplate t = tplMap.get(c.getTemplateId());
            BigDecimal discount = MallAmountCalculator.couponDiscount(t, goodsAmount);
            if (discount.signum() > 0) {
                result.add(toVO(c, t, discount));
            }
        }
        result.sort((a, b) -> b.discount().compareTo(a.discount()));
        return result;
    }

    public MallCouponTemplate getTemplate(Long id) {
        return templateMapper.selectById(id);
    }

    /** 校验并返回用户持有的可用券（未使用、未过期、属于本人） */
    public MallCoupon requireUsable(Long userId, Long couponId) {
        MallCoupon c = couponMapper.selectById(couponId);
        if (c == null || !userId.equals(c.getUserId())) {
            throw new BusinessException(400, "优惠券不可用");
        }
        if (!"UNUSED".equals(c.getStatus())) {
            throw new BusinessException(409, "优惠券已使用或已过期");
        }
        if (c.getExpireTime() != null && c.getExpireTime().isBefore(LocalDateTime.now())) {
            throw new BusinessException(400, "优惠券已过期");
        }
        return c;
    }

    /** 下单锁定：UNUSED -> USED（CAS） */
    public void lockCoupon(Long userId, Long couponId, String orderNo) {
        int updated = couponMapper.update(null, new LambdaUpdateWrapper<MallCoupon>()
                .eq(MallCoupon::getId, couponId)
                .eq(MallCoupon::getUserId, userId)
                .eq(MallCoupon::getStatus, "UNUSED")
                .set(MallCoupon::getStatus, "USED")
                .set(MallCoupon::getOrderNo, orderNo)
                .set(MallCoupon::getUsedAt, LocalDateTime.now()));
        if (updated == 0) {
            throw new BusinessException(409, "优惠券不可用");
        }
    }

    /** 取消/整单退款释放：USED -> UNUSED（未过期）或 EXPIRED */
    public void releaseCoupon(Long couponId, String orderNo) {
        if (couponId == null) {
            return;
        }
        MallCoupon c = couponMapper.selectById(couponId);
        if (c == null) {
            return;
        }
        String target = c.getExpireTime() != null && c.getExpireTime().isBefore(LocalDateTime.now())
                ? "EXPIRED" : "UNUSED";
        couponMapper.update(null, new LambdaUpdateWrapper<MallCoupon>()
                .eq(MallCoupon::getId, couponId)
                .eq(MallCoupon::getStatus, "USED")
                .eq(MallCoupon::getOrderNo, orderNo)
                .set(MallCoupon::getStatus, target)
                .set(MallCoupon::getOrderNo, null)
                .set(MallCoupon::getUsedAt, null));
    }

    private CouponVO toVO(MallCoupon c, MallCouponTemplate t, BigDecimal discount) {
        return new CouponVO(
                c.getId(), c.getTemplateId(),
                t == null ? null : t.getName(),
                t == null ? null : t.getType(),
                t == null ? null : t.getThresholdAmount(),
                t == null ? null : t.getDiscountAmount(),
                t == null ? null : t.getDiscountRate(),
                t == null ? null : t.getMaxDiscount(),
                c.getStatus(), c.getOrderNo(), c.getExpireTime(), discount);
    }
}
