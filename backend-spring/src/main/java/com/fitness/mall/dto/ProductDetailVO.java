package com.fitness.mall.dto;

import com.fitness.mall.entity.MallProduct;
import com.fitness.mall.entity.MallSku;

import java.util.List;

public record ProductDetailVO(MallProduct product, List<MallSku> skus) {
}
