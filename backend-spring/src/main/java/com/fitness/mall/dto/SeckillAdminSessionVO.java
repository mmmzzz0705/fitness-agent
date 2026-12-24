package com.fitness.mall.dto;

import com.fitness.mall.entity.MallSeckillItem;
import com.fitness.mall.entity.MallSeckillSession;

import java.util.List;

public record SeckillAdminSessionVO(
        MallSeckillSession session,
        String phase,
        List<MallSeckillItem> items) {
}
