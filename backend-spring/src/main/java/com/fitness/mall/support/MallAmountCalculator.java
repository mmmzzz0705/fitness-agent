package com.fitness.mall.support;

import com.fitness.mall.config.MallProperties;
import com.fitness.mall.entity.MallCouponTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 金额计算（纯函数，便于单测）：运费、优惠券抵扣、实付金额。
 */
public final class MallAmountCalculator {

    /** 实付商品金额下限：优惠后至少 0.01 元，避免 0 元单 */
    private static final BigDecimal MIN_PAYABLE = new BigDecimal("0.01");

    private MallAmountCalculator() {
    }

    public static BigDecimal freight(BigDecimal physicalAmount, MallProperties.Freight cfg) {
        if (physicalAmount == null || physicalAmount.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (cfg.getFreeThreshold() != null && physicalAmount.compareTo(cfg.getFreeThreshold()) >= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal fixed = cfg.getFixed() == null ? BigDecimal.ZERO : cfg.getFixed();
        return fixed.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 计算优惠券对商品金额的抵扣额；不满足门槛或类型未知返回 0。
     */
    public static BigDecimal couponDiscount(MallCouponTemplate t, BigDecimal goodsAmount) {
        if (t == null || goodsAmount == null || goodsAmount.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (t.getThresholdAmount() != null && goodsAmount.compareTo(t.getThresholdAmount()) < 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal discount = BigDecimal.ZERO;
        String type = t.getType() == null ? "" : t.getType();
        switch (type) {
            case "FULL_REDUCTION" -> discount = t.getDiscountAmount() == null ? BigDecimal.ZERO : t.getDiscountAmount();
            case "NO_THRESHOLD" -> discount = t.getDiscountAmount() == null
                    ? BigDecimal.ZERO : t.getDiscountAmount().min(goodsAmount);
            case "DISCOUNT" -> {
                if (t.getDiscountRate() == null) {
                    return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                }
                BigDecimal raw = goodsAmount.multiply(BigDecimal.ONE.subtract(t.getDiscountRate()))
                        .setScale(2, RoundingMode.HALF_UP);
                if (t.getMaxDiscount() != null) {
                    raw = raw.min(t.getMaxDiscount());
                }
                discount = raw.min(goodsAmount);
            }
            default -> discount = BigDecimal.ZERO;
        }
        if (discount.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal cap = goodsAmount.subtract(MIN_PAYABLE);
        if (cap.signum() < 0) {
            cap = BigDecimal.ZERO;
        }
        return discount.min(cap).setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal payable(BigDecimal goodsAmount, BigDecimal discount, BigDecimal freight) {
        BigDecimal goods = goodsAmount == null ? BigDecimal.ZERO : goodsAmount;
        BigDecimal disc = discount == null ? BigDecimal.ZERO : discount;
        BigDecimal fre = freight == null ? BigDecimal.ZERO : freight;
        BigDecimal pay = goods.subtract(disc).add(fre);
        if (pay.signum() < 0) {
            pay = BigDecimal.ZERO;
        }
        return pay.setScale(2, RoundingMode.HALF_UP);
    }
}
