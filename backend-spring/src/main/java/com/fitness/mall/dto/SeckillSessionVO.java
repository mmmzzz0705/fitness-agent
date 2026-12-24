package com.fitness.mall.dto;

import com.fitness.mall.entity.MallSeckillSession;

import java.util.List;

public record SeckillSessionVO(
        MallSeckillSession session,
        String phase,
        List<SeckillItemVO> items) {
}
