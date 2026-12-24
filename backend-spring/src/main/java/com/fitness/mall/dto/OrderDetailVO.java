package com.fitness.mall.dto;

import com.fitness.mall.entity.MallOrder;
import com.fitness.mall.entity.MallOrderItem;
import com.fitness.mall.entity.MallPayment;
import com.fitness.mall.entity.MallRefund;
import com.fitness.mall.entity.MallSubOrder;

import java.util.List;

public record OrderDetailVO(
        MallOrder order,
        List<MallSubOrder> subOrders,
        List<MallOrderItem> items,
        MallPayment payment,
        List<MallRefund> refunds) {
}
