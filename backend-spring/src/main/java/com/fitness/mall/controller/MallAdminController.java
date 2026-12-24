package com.fitness.mall.controller;

import com.fitness.common.PageVO;
import com.fitness.common.Result;
import com.fitness.mall.dto.BlacklistRequest;
import com.fitness.mall.dto.CategoryRequest;
import com.fitness.mall.dto.CouponTemplateRequest;
import com.fitness.mall.dto.OrderDetailVO;
import com.fitness.mall.dto.ProductDetailVO;
import com.fitness.mall.dto.ProductRequest;
import com.fitness.mall.dto.RefundRejectRequest;
import com.fitness.mall.dto.SeckillAdminSessionVO;
import com.fitness.mall.dto.SeckillSessionRequest;
import com.fitness.mall.dto.ShipRequest;
import com.fitness.mall.entity.MallCategory;
import com.fitness.mall.entity.MallCouponTemplate;
import com.fitness.mall.entity.MallOrder;
import com.fitness.mall.entity.MallProduct;
import com.fitness.mall.entity.MallRefund;
import com.fitness.mall.service.CouponService;
import com.fitness.mall.service.OrderService;
import com.fitness.mall.service.ProductService;
import com.fitness.mall.service.RefundService;
import com.fitness.mall.service.SeckillService;
import com.fitness.mall.support.RiskService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 管理端接口：/api/v1/admin/** 由 AdminRoleInterceptor 校验 user.role=ADMIN。
 */
@RestController
@RequestMapping("/api/v1/admin/mall")
public class MallAdminController {

    private final ProductService productService;
    private final CouponService couponService;
    private final OrderService orderService;
    private final RefundService refundService;
    private final SeckillService seckillService;
    private final RiskService riskService;

    public MallAdminController(ProductService productService, CouponService couponService,
                               OrderService orderService, RefundService refundService,
                               SeckillService seckillService, RiskService riskService) {
        this.productService = productService;
        this.couponService = couponService;
        this.orderService = orderService;
        this.refundService = refundService;
        this.seckillService = seckillService;
        this.riskService = riskService;
    }

    // ------------------------------------------------------------------ 分类

    @GetMapping("/categories")
    public Result<List<MallCategory>> categories() {
        return Result.ok(productService.listCategories(false));
    }

    @PostMapping("/categories")
    public Result<MallCategory> createCategory(@Valid @RequestBody CategoryRequest req) {
        return Result.ok(productService.createCategory(req));
    }

    @PutMapping("/categories/{id}")
    public Result<MallCategory> updateCategory(@PathVariable Long id, @Valid @RequestBody CategoryRequest req) {
        return Result.ok(productService.updateCategory(id, req));
    }

    @DeleteMapping("/categories/{id}")
    public Result<Void> deleteCategory(@PathVariable Long id) {
        productService.deleteCategory(id);
        return Result.ok();
    }

    // ------------------------------------------------------------------ 商品

    @GetMapping("/products")
    public Result<PageVO<MallProduct>> products(@RequestParam(required = false) Long categoryId,
                                                @RequestParam(required = false) String keyword,
                                                @RequestParam(defaultValue = "1") long page,
                                                @RequestParam(defaultValue = "10") long size) {
        return Result.ok(productService.pageProducts(categoryId, keyword, false, page, size));
    }

    @GetMapping("/products/{id}")
    public Result<ProductDetailVO> productDetail(@PathVariable Long id) {
        return Result.ok(productService.adminGetProduct(id));
    }

    @PostMapping("/products")
    public Result<ProductDetailVO> createProduct(@Valid @RequestBody ProductRequest req) {
        return Result.ok(productService.createProduct(req));
    }

    @PutMapping("/products/{id}")
    public Result<ProductDetailVO> updateProduct(@PathVariable Long id, @Valid @RequestBody ProductRequest req) {
        return Result.ok(productService.updateProduct(id, req));
    }

    @DeleteMapping("/products/{id}")
    public Result<Void> offShelfProduct(@PathVariable Long id) {
        productService.offShelfProduct(id);
        return Result.ok();
    }

    // ------------------------------------------------------------------ 优惠券模板

    @GetMapping("/coupon-templates")
    public Result<List<MallCouponTemplate>> couponTemplates() {
        return Result.ok(couponService.listTemplates());
    }

    @PostMapping("/coupon-templates")
    public Result<MallCouponTemplate> createCouponTemplate(@Valid @RequestBody CouponTemplateRequest req) {
        return Result.ok(couponService.createTemplate(req));
    }

    @PutMapping("/coupon-templates/{id}")
    public Result<MallCouponTemplate> updateCouponTemplate(@PathVariable Long id,
                                                           @Valid @RequestBody CouponTemplateRequest req) {
        return Result.ok(couponService.updateTemplate(id, req));
    }

    // ------------------------------------------------------------------ 订单 / 发货

    @GetMapping("/orders")
    public Result<PageVO<MallOrder>> orders(@RequestParam(required = false) String status,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(defaultValue = "1") long page,
                                            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(orderService.adminListOrders(status, keyword, page, size));
    }

    @GetMapping("/orders/{orderNo}")
    public Result<OrderDetailVO> orderDetail(@PathVariable String orderNo) {
        return Result.ok(orderService.adminDetail(orderNo));
    }

    @PostMapping("/sub-orders/{subOrderNo}/ship")
    public Result<Void> ship(@PathVariable String subOrderNo, @Valid @RequestBody ShipRequest req) {
        orderService.ship(subOrderNo, req.trackingNo());
        return Result.ok();
    }

    // ------------------------------------------------------------------ 秒杀管理

    @GetMapping("/seckill/sessions")
    public Result<List<SeckillAdminSessionVO>> seckillSessions() {
        return Result.ok(seckillService.adminListSessions());
    }

    @GetMapping("/seckill/sessions/{id}")
    public Result<SeckillAdminSessionVO> seckillSession(@PathVariable Long id) {
        return Result.ok(seckillService.adminSessionDetail(id));
    }

    @PostMapping("/seckill/sessions")
    public Result<SeckillAdminSessionVO> createSeckillSession(@Valid @RequestBody SeckillSessionRequest req) {
        return Result.ok(seckillService.createSession(req));
    }

    @PutMapping("/seckill/sessions/{id}")
    public Result<SeckillAdminSessionVO> updateSeckillSession(@PathVariable Long id,
                                                              @Valid @RequestBody SeckillSessionRequest req) {
        return Result.ok(seckillService.updateSession(id, req));
    }

    @PostMapping("/seckill/items/{itemId}/preheat")
    public Result<Map<String, Object>> preheatSeckillItem(@PathVariable Long itemId) {
        return Result.ok(seckillService.preheatByItem(itemId));
    }

    // ------------------------------------------------------------------ 风控黑名单

    @GetMapping("/risk/blacklist")
    public Result<List<String>> blacklist(@RequestParam(defaultValue = "USER") String type) {
        return Result.ok(riskService.list(type));
    }

    @PostMapping("/risk/blacklist")
    public Result<Void> addBlacklist(@Valid @RequestBody BlacklistRequest req) {
        riskService.add(req.type(), req.value());
        return Result.ok();
    }

    @DeleteMapping("/risk/blacklist")
    public Result<Void> removeBlacklist(@RequestParam String type, @RequestParam String value) {
        riskService.remove(type, value);
        return Result.ok();
    }

    // ------------------------------------------------------------------ 退款审核

    @GetMapping("/refunds")
    public Result<PageVO<MallRefund>> refunds(@RequestParam(required = false) String status,
                                              @RequestParam(defaultValue = "1") long page,
                                              @RequestParam(defaultValue = "10") long size) {
        return Result.ok(refundService.adminList(status, page, size));
    }

    @PostMapping("/refunds/{refundNo}/approve")
    public Result<Void> approveRefund(@PathVariable String refundNo) {
        refundService.approve(refundNo);
        return Result.ok();
    }

    @PostMapping("/refunds/{refundNo}/reject")
    public Result<Void> rejectRefund(@PathVariable String refundNo,
                                     @Valid @RequestBody RefundRejectRequest req) {
        refundService.reject(refundNo, req.reason());
        return Result.ok();
    }
}
