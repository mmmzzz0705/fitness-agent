package com.fitness.mall.support;

import com.fitness.mall.config.MallProperties;
import com.fitness.mall.entity.MallCouponTemplate;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MallAmountCalculatorTest {

    private MallProperties.Freight freightCfg() {
        MallProperties.Freight f = new MallProperties.Freight();
        f.setFixed(new BigDecimal("8.00"));
        f.setFreeThreshold(new BigDecimal("99.00"));
        return f;
    }

    private MallCouponTemplate tpl(String type, String threshold, String amount, String rate, String max) {
        MallCouponTemplate t = new MallCouponTemplate();
        t.setType(type);
        t.setThresholdAmount(threshold == null ? null : new BigDecimal(threshold));
        t.setDiscountAmount(amount == null ? null : new BigDecimal(amount));
        t.setDiscountRate(rate == null ? null : new BigDecimal(rate));
        t.setMaxDiscount(max == null ? null : new BigDecimal(max));
        return t;
    }

    @Test
    void freightIsZeroWhenNoPhysicalGoods() {
        assertEquals(0, BigDecimal.ZERO.compareTo(
                MallAmountCalculator.freight(BigDecimal.ZERO, freightCfg())));
    }

    @Test
    void freightIsFixedBelowFreeThreshold() {
        assertEquals(new BigDecimal("8.00"),
                MallAmountCalculator.freight(new BigDecimal("98.99"), freightCfg()));
    }

    @Test
    void freightIsFreeAtOrAboveThreshold() {
        assertEquals(0, BigDecimal.ZERO.compareTo(
                MallAmountCalculator.freight(new BigDecimal("99.00"), freightCfg())));
        assertEquals(0, BigDecimal.ZERO.compareTo(
                MallAmountCalculator.freight(new BigDecimal("150.00"), freightCfg())));
    }

    @Test
    void fullReductionRequiresThreshold() {
        MallCouponTemplate t = tpl("FULL_REDUCTION", "99", "10", null, null);
        assertEquals(0, BigDecimal.ZERO.compareTo(
                MallAmountCalculator.couponDiscount(t, new BigDecimal("98.00"))));
        assertEquals(new BigDecimal("10.00"),
                MallAmountCalculator.couponDiscount(t, new BigDecimal("99.00")));
    }

    @Test
    void noThresholdCouponNeverExceedsGoodsAmount() {
        MallCouponTemplate t = tpl("NO_THRESHOLD", "0", "5", null, null);
        assertEquals(new BigDecimal("5.00"),
                MallAmountCalculator.couponDiscount(t, new BigDecimal("50.00")));
        // 商品 3 元时优惠封顶 2.99，保证实付至少 0.01
        assertEquals(new BigDecimal("2.99"),
                MallAmountCalculator.couponDiscount(t, new BigDecimal("3.00")));
    }

    @Test
    void discountCouponCapsAtMaxDiscount() {
        MallCouponTemplate t = tpl("DISCOUNT", "50", null, "0.85", "20");
        // 100 * 15% = 15 < 20
        assertEquals(new BigDecimal("15.00"),
                MallAmountCalculator.couponDiscount(t, new BigDecimal("100.00")));
        // 200 * 15% = 30 -> 封顶 20
        assertEquals(new BigDecimal("20.00"),
                MallAmountCalculator.couponDiscount(t, new BigDecimal("200.00")));
        // 未达门槛 50 不可用
        assertEquals(0, BigDecimal.ZERO.compareTo(
                MallAmountCalculator.couponDiscount(t, new BigDecimal("49.00"))));
    }

    @Test
    void payableAddsFreightAndNeverNegative() {
        assertEquals(new BigDecimal("107.00"), MallAmountCalculator.payable(
                new BigDecimal("109.00"), new BigDecimal("10.00"), new BigDecimal("8.00")));
        // 优惠大于商品金额时实付兜底为 0（正常链路下 couponDiscount 已保证最多减到 0.01）
        assertEquals(0, BigDecimal.ZERO.compareTo(MallAmountCalculator.payable(
                new BigDecimal("10.00"), new BigDecimal("20.00"), BigDecimal.ZERO)));
    }
}
