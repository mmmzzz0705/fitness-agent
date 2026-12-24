package com.fitness.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fitness.common.BusinessException;
import com.fitness.mall.dto.CartAddRequest;
import com.fitness.mall.dto.CartItemVO;
import com.fitness.mall.dto.CartUpdateRequest;
import com.fitness.mall.entity.MallCartItem;
import com.fitness.mall.entity.MallProduct;
import com.fitness.mall.entity.MallSku;
import com.fitness.mall.mapper.MallCartItemMapper;
import com.fitness.mall.mapper.MallProductMapper;
import com.fitness.mall.mapper.MallSkuMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CartService {

    private final MallCartItemMapper cartItemMapper;
    private final MallSkuMapper skuMapper;
    private final MallProductMapper productMapper;

    public CartService(MallCartItemMapper cartItemMapper, MallSkuMapper skuMapper, MallProductMapper productMapper) {
        this.cartItemMapper = cartItemMapper;
        this.skuMapper = skuMapper;
        this.productMapper = productMapper;
    }

    public List<CartItemVO> list(Long userId) {
        List<MallCartItem> items = cartItemMapper.selectList(new LambdaQueryWrapper<MallCartItem>()
                .eq(MallCartItem::getUserId, userId).orderByDesc(MallCartItem::getId));
        if (items.isEmpty()) {
            return List.of();
        }
        List<Long> skuIds = items.stream().map(MallCartItem::getSkuId).distinct().collect(Collectors.toList());
        Map<Long, MallSku> skuMap = skuMapper.selectBatchIds(skuIds).stream()
                .collect(Collectors.toMap(MallSku::getId, Function.identity()));
        List<Long> productIds = skuMap.values().stream().map(MallSku::getProductId).distinct().collect(Collectors.toList());
        Map<Long, MallProduct> productMap = productIds.isEmpty() ? Map.of()
                : productMapper.selectBatchIds(productIds).stream()
                        .collect(Collectors.toMap(MallProduct::getId, Function.identity()));
        List<CartItemVO> result = new ArrayList<>();
        for (MallCartItem item : items) {
            MallSku sku = skuMap.get(item.getSkuId());
            MallProduct product = sku == null ? null : productMap.get(sku.getProductId());
            boolean valid = sku != null && sku.getStatus() != null && sku.getStatus() == 1
                    && product != null && product.getStatus() != null && product.getStatus() == 1;
            BigDecimal price = sku == null || sku.getPrice() == null ? BigDecimal.ZERO : sku.getPrice();
            BigDecimal subtotal = price.multiply(BigDecimal.valueOf(item.getQuantity()));
            result.add(new CartItemVO(
                    item.getId(), item.getSkuId(),
                    product == null ? null : product.getId(),
                    product == null ? "商品已下架" : product.getName(),
                    sku == null ? "" : sku.getName(),
                    sku == null ? null : sku.getImageUrl(),
                    price, sku == null ? 0 : sku.getStock(),
                    item.getQuantity(), item.getChecked(),
                    product == null ? null : product.getProductType(),
                    product == null ? null : product.getVirtualType(),
                    valid, subtotal));
        }
        return result;
    }

    public void add(Long userId, CartAddRequest req) {
        MallSku sku = skuMapper.selectById(req.skuId());
        if (sku == null || sku.getStatus() == null || sku.getStatus() != 1) {
            throw new BusinessException(404, "商品规格不存在或已下架");
        }
        MallProduct product = productMapper.selectById(sku.getProductId());
        if (product == null || product.getStatus() == null || product.getStatus() != 1) {
            throw new BusinessException(400, "商品已下架");
        }
        MallCartItem existing = cartItemMapper.selectOne(new LambdaQueryWrapper<MallCartItem>()
                .eq(MallCartItem::getUserId, userId).eq(MallCartItem::getSkuId, req.skuId()));
        int newQty = (existing == null ? 0 : existing.getQuantity()) + req.quantity();
        if (newQty > 99) {
            throw new BusinessException(400, "单件商品最多购买 99 件");
        }
        if (sku.getStock() != null && newQty > sku.getStock()) {
            throw new BusinessException(409, "库存不足");
        }
        if (existing == null) {
            MallCartItem item = new MallCartItem();
            item.setUserId(userId);
            item.setSkuId(req.skuId());
            item.setQuantity(req.quantity());
            item.setChecked(1);
            try {
                cartItemMapper.insert(item);
            } catch (DuplicateKeyException e) {
                // 并发加购同一 SKU：回退为累加更新
                MallCartItem again = cartItemMapper.selectOne(new LambdaQueryWrapper<MallCartItem>()
                        .eq(MallCartItem::getUserId, userId).eq(MallCartItem::getSkuId, req.skuId()));
                again.setQuantity(Math.min(99, again.getQuantity() + req.quantity()));
                cartItemMapper.updateById(again);
            }
        } else {
            existing.setQuantity(newQty);
            cartItemMapper.updateById(existing);
        }
    }

    public void update(Long userId, Long id, CartUpdateRequest req) {
        MallCartItem item = requireOwned(userId, id);
        if (req.quantity() != null) {
            MallSku sku = skuMapper.selectById(item.getSkuId());
            if (sku != null && sku.getStock() != null && req.quantity() > sku.getStock()) {
                throw new BusinessException(409, "库存不足");
            }
            item.setQuantity(req.quantity());
        }
        if (req.checked() != null) {
            item.setChecked(req.checked() == 0 ? 0 : 1);
        }
        cartItemMapper.updateById(item);
    }

    public void delete(Long userId, Long id) {
        requireOwned(userId, id);
        cartItemMapper.deleteById(id);
    }

    public void clear(Long userId) {
        cartItemMapper.delete(new LambdaQueryWrapper<MallCartItem>().eq(MallCartItem::getUserId, userId));
    }

    private MallCartItem requireOwned(Long userId, Long id) {
        MallCartItem item = cartItemMapper.selectById(id);
        if (item == null) {
            throw new BusinessException(404, "购物车条目不存在");
        }
        if (!userId.equals(item.getUserId())) {
            throw new BusinessException(403, "无权访问该购物车条目");
        }
        return item;
    }
}
