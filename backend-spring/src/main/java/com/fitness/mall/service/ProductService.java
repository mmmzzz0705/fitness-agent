package com.fitness.mall.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fitness.common.BusinessException;
import com.fitness.common.PageVO;
import com.fitness.mall.config.MallRedisKeys;
import com.fitness.mall.dto.CategoryRequest;
import com.fitness.mall.dto.ProductDetailVO;
import com.fitness.mall.dto.ProductRequest;
import com.fitness.mall.dto.SkuRequest;
import com.fitness.mall.entity.MallCartItem;
import com.fitness.mall.entity.MallCategory;
import com.fitness.mall.entity.MallProduct;
import com.fitness.mall.entity.MallSku;
import com.fitness.mall.mapper.MallCartItemMapper;
import com.fitness.mall.mapper.MallCategoryMapper;
import com.fitness.mall.mapper.MallProductMapper;
import com.fitness.mall.mapper.MallSkuMapper;
import com.fitness.mall.support.MallCache;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class ProductService {

    private static final Duration DETAIL_TTL = Duration.ofMinutes(10);
    private static final Duration NULL_TTL = Duration.ofSeconds(60);

    private final MallCategoryMapper categoryMapper;
    private final MallProductMapper productMapper;
    private final MallSkuMapper skuMapper;
    private final MallCartItemMapper cartItemMapper;
    private final MallCache cache;

    public ProductService(MallCategoryMapper categoryMapper, MallProductMapper productMapper,
                          MallSkuMapper skuMapper, MallCartItemMapper cartItemMapper, MallCache cache) {
        this.categoryMapper = categoryMapper;
        this.productMapper = productMapper;
        this.skuMapper = skuMapper;
        this.cartItemMapper = cartItemMapper;
        this.cache = cache;
    }

    // ------------------------------------------------------------------ 分类

    public List<MallCategory> listCategories(boolean onlyEnabled) {
        LambdaQueryWrapper<MallCategory> qw = new LambdaQueryWrapper<>();
        if (onlyEnabled) {
            qw.eq(MallCategory::getStatus, 1);
        }
        qw.orderByAsc(MallCategory::getSortOrder).orderByAsc(MallCategory::getId);
        return categoryMapper.selectList(qw);
    }

    public MallCategory createCategory(CategoryRequest req) {
        MallCategory c = new MallCategory();
        c.setName(req.name().trim());
        c.setIcon(req.icon());
        c.setSortOrder(req.sortOrder() == null ? 0 : req.sortOrder());
        c.setStatus(req.status() == null ? 1 : req.status());
        categoryMapper.insert(c);
        return c;
    }

    public MallCategory updateCategory(Long id, CategoryRequest req) {
        MallCategory c = categoryMapper.selectById(id);
        if (c == null) {
            throw new BusinessException(404, "分类不存在");
        }
        c.setName(req.name().trim());
        c.setIcon(req.icon());
        if (req.sortOrder() != null) {
            c.setSortOrder(req.sortOrder());
        }
        if (req.status() != null) {
            c.setStatus(req.status());
        }
        categoryMapper.updateById(c);
        return c;
    }

    public void deleteCategory(Long id) {
        Long count = productMapper.selectCount(new LambdaQueryWrapper<MallProduct>().eq(MallProduct::getCategoryId, id));
        if (count != null && count > 0) {
            throw new BusinessException(400, "分类下仍有商品，不能删除");
        }
        categoryMapper.deleteById(id);
    }

    // ------------------------------------------------------------------ 商品查询

    public PageVO<MallProduct> pageProducts(Long categoryId, String keyword, boolean onlyOnSale, long page, long size) {
        long safePage = Math.max(1, page);
        long safeSize = Math.max(1, Math.min(size, 100));
        LambdaQueryWrapper<MallProduct> qw = new LambdaQueryWrapper<>();
        if (onlyOnSale) {
            qw.eq(MallProduct::getStatus, 1);
        }
        if (categoryId != null) {
            qw.eq(MallProduct::getCategoryId, categoryId);
        }
        if (keyword != null && !keyword.isBlank()) {
            qw.like(MallProduct::getName, keyword.trim());
        }
        qw.orderByDesc(MallProduct::getId);
        Page<MallProduct> p = productMapper.selectPage(new Page<>(safePage, safeSize), qw);
        return new PageVO<>(p.getRecords(), p.getTotal(), safePage, safeSize);
    }

    /** 用户端商品详情（Cache Aside + 空值缓存） */
    public ProductDetailVO getProductDetail(Long id) {
        String key = MallRedisKeys.product(id);
        String cached = cache.getRaw(key);
        if (cached != null) {
            if (MallCache.NULL_MARK.equals(cached)) {
                throw new BusinessException(404, "商品不存在或已下架");
            }
            ProductDetailVO vo = cache.parse(cached, ProductDetailVO.class);
            if (vo != null) {
                return vo;
            }
        }
        MallProduct product = productMapper.selectById(id);
        if (product == null || product.getStatus() == null || product.getStatus() != 1) {
            cache.putNull(key, NULL_TTL);
            throw new BusinessException(404, "商品不存在或已下架");
        }
        List<MallSku> skus = skuMapper.selectList(new LambdaQueryWrapper<MallSku>()
                .eq(MallSku::getProductId, id).eq(MallSku::getStatus, 1).orderByAsc(MallSku::getId));
        ProductDetailVO vo = new ProductDetailVO(product, skus);
        cache.put(key, vo, DETAIL_TTL);
        return vo;
    }

    public ProductDetailVO adminGetProduct(Long id) {
        MallProduct product = productMapper.selectById(id);
        if (product == null) {
            throw new BusinessException(404, "商品不存在");
        }
        List<MallSku> skus = skuMapper.selectList(new LambdaQueryWrapper<MallSku>()
                .eq(MallSku::getProductId, id).orderByAsc(MallSku::getId));
        return new ProductDetailVO(product, skus);
    }

    // ------------------------------------------------------------------ 商品管理

    @Transactional
    public ProductDetailVO createProduct(ProductRequest req) {
        validateProductRequest(req);
        MallProduct p = new MallProduct();
        applyProduct(p, req);
        p.setSales(0);
        productMapper.insert(p);
        for (SkuRequest sr : req.skus()) {
            insertSku(p.getId(), sr, req.coverUrl());
        }
        return adminGetProduct(p.getId());
    }

    @Transactional
    public ProductDetailVO updateProduct(Long id, ProductRequest req) {
        MallProduct p = productMapper.selectById(id);
        if (p == null) {
            throw new BusinessException(404, "商品不存在");
        }
        validateProductRequest(req);
        applyProduct(p, req);
        productMapper.updateById(p);

        List<MallSku> existing = skuMapper.selectList(new LambdaQueryWrapper<MallSku>().eq(MallSku::getProductId, id));
        Set<Long> keepIds = new HashSet<>();
        for (SkuRequest sr : req.skus()) {
            MallSku old = existing.stream().filter(s -> s.getId().equals(sr.id())).findFirst().orElse(null);
            if (old != null) {
                old.setName(sr.name());
                old.setSpec(sr.spec() == null ? "{}" : sr.spec());
                old.setPrice(sr.price());
                old.setOriginalPrice(sr.originalPrice());
                old.setStock(sr.stock());
                old.setImageUrl(sr.imageUrl() == null ? req.coverUrl() : sr.imageUrl());
                old.setStatus(sr.status() == null ? 1 : sr.status());
                skuMapper.updateById(old);
                keepIds.add(old.getId());
            } else {
                insertSku(id, sr, req.coverUrl());
            }
        }
        for (MallSku old : existing) {
            if (!keepIds.contains(old.getId())) {
                cartItemMapper.delete(new LambdaQueryWrapper<MallCartItem>().eq(MallCartItem::getSkuId, old.getId()));
                skuMapper.deleteById(old.getId());
            }
        }
        cache.evict(MallRedisKeys.product(id));
        return adminGetProduct(id);
    }

    /** 下架商品（软删除，保留订单/明细快照引用） */
    public void offShelfProduct(Long id) {
        MallProduct p = productMapper.selectById(id);
        if (p == null) {
            throw new BusinessException(404, "商品不存在");
        }
        p.setStatus(0);
        productMapper.updateById(p);
        cache.evict(MallRedisKeys.product(id));
    }

    private void validateProductRequest(ProductRequest req) {
        MallCategory category = categoryMapper.selectById(req.categoryId());
        if (category == null) {
            throw new BusinessException(400, "分类不存在");
        }
        String type = req.productType();
        if (!"PHYSICAL".equals(type) && !"VIRTUAL".equals(type)) {
            throw new BusinessException(400, "商品类型不合法");
        }
        if ("VIRTUAL".equals(type)) {
            String vt = req.virtualType();
            if (!"MEMBERSHIP".equals(vt) && !"COURSE".equals(vt) && !"PLAN".equals(vt)) {
                throw new BusinessException(400, "虚拟商品类型不合法");
            }
            if ("MEMBERSHIP".equals(vt) && (req.membershipDays() == null || req.membershipDays() < 1)) {
                throw new BusinessException(400, "会员商品必须填写有效天数");
            }
        }
    }

    private void applyProduct(MallProduct p, ProductRequest req) {
        p.setCategoryId(req.categoryId());
        p.setName(req.name().trim());
        p.setSubtitle(req.subtitle());
        p.setDescription(req.description());
        p.setCoverUrl(req.coverUrl());
        p.setImages(req.images() == null ? "[]" : req.images());
        p.setProductType(req.productType());
        p.setVirtualType("VIRTUAL".equals(req.productType()) ? req.virtualType() : null);
        p.setMembershipDays("VIRTUAL".equals(req.productType()) ? req.membershipDays() : null);
        p.setStatus(req.status() == null ? 1 : req.status());
    }

    private void insertSku(Long productId, SkuRequest sr, String fallbackImage) {
        MallSku sku = new MallSku();
        sku.setProductId(productId);
        sku.setName(sr.name());
        sku.setSpec(sr.spec() == null ? "{}" : sr.spec());
        sku.setPrice(sr.price());
        sku.setOriginalPrice(sr.originalPrice());
        sku.setStock(sr.stock());
        sku.setImageUrl(sr.imageUrl() == null ? fallbackImage : sr.imageUrl());
        sku.setStatus(sr.status() == null ? 1 : sr.status());
        skuMapper.insert(sku);
    }

    /** 供其他 service 批量加载商品（不缓存） */
    public List<MallProduct> listProductsByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return new ArrayList<>();
        }
        return productMapper.selectBatchIds(ids);
    }
}
