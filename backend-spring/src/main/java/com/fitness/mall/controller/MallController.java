package com.fitness.mall.controller;

import com.fitness.common.PageVO;
import com.fitness.common.Result;
import com.fitness.mall.dto.AddressRequest;
import com.fitness.mall.dto.CartAddRequest;
import com.fitness.mall.dto.CartItemVO;
import com.fitness.mall.dto.CartUpdateRequest;
import com.fitness.mall.dto.CouponVO;
import com.fitness.mall.dto.OrderCreateRequest;
import com.fitness.mall.dto.OrderDetailVO;
import com.fitness.mall.dto.OrderPreviewRequest;
import com.fitness.mall.dto.OrderPreviewVO;
import com.fitness.mall.dto.PayRequest;
import com.fitness.mall.dto.PayResultVO;
import com.fitness.mall.dto.PaymentStatusVO;
import com.fitness.mall.dto.RefundApplyRequest;
import com.fitness.mall.entity.MallAddress;
import com.fitness.mall.entity.MallCategory;
import com.fitness.mall.entity.MallEntitlement;
import com.fitness.mall.entity.MallOrder;
import com.fitness.mall.entity.MallProduct;
import com.fitness.mall.entity.MallRefund;
import com.fitness.mall.dto.CaptchaVO;
import com.fitness.mall.dto.ProductDetailVO;
import com.fitness.mall.dto.SeckillOrderRequest;
import com.fitness.mall.dto.SeckillOrderResponse;
import com.fitness.mall.dto.SeckillResultVO;
import com.fitness.mall.dto.SeckillSessionVO;
import com.fitness.mall.service.AddressService;
import com.fitness.mall.service.CartService;
import com.fitness.mall.service.CouponService;
import com.fitness.mall.service.EntitlementService;
import com.fitness.mall.service.OrderService;
import com.fitness.mall.service.PaymentService;
import com.fitness.mall.service.ProductService;
import com.fitness.mall.service.RefundService;
import com.fitness.mall.service.SeckillService;
import com.fitness.mall.support.CaptchaService;
import com.fitness.security.UserContext;
import jakarta.servlet.http.HttpServletRequest;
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

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/mall")
public class MallController {

    private final ProductService productService;
    private final CartService cartService;
    private final AddressService addressService;
    private final CouponService couponService;
    private final OrderService orderService;
    private final PaymentService paymentService;
    private final RefundService refundService;
    private final EntitlementService entitlementService;
    private final SeckillService seckillService;
    private final CaptchaService captchaService;

    public MallController(ProductService productService, CartService cartService, AddressService addressService,
                          CouponService couponService, OrderService orderService, PaymentService paymentService,
                          RefundService refundService, EntitlementService entitlementService,
                          SeckillService seckillService, CaptchaService captchaService) {
        this.productService = productService;
        this.cartService = cartService;
        this.addressService = addressService;
        this.couponService = couponService;
        this.orderService = orderService;
        this.paymentService = paymentService;
        this.refundService = refundService;
        this.entitlementService = entitlementService;
        this.seckillService = seckillService;
        this.captchaService = captchaService;
    }

    // ------------------------------------------------------------------ 商品

    @GetMapping("/categories")
    public Result<List<MallCategory>> categories() {
        return Result.ok(productService.listCategories(true));
    }

    @GetMapping("/products")
    public Result<PageVO<MallProduct>> products(@RequestParam(required = false) Long categoryId,
                                                @RequestParam(required = false) String keyword,
                                                @RequestParam(defaultValue = "1") long page,
                                                @RequestParam(defaultValue = "12") long size) {
        return Result.ok(productService.pageProducts(categoryId, keyword, true, page, size));
    }

    @GetMapping("/products/{id}")
    public Result<ProductDetailVO> productDetail(@PathVariable Long id) {
        return Result.ok(productService.getProductDetail(id));
    }

    // ------------------------------------------------------------------ 购物车

    @GetMapping("/cart")
    public Result<List<CartItemVO>> cart() {
        return Result.ok(cartService.list(UserContext.userId()));
    }

    @PostMapping("/cart/items")
    public Result<Void> addCart(@Valid @RequestBody CartAddRequest req) {
        cartService.add(UserContext.userId(), req);
        return Result.ok();
    }

    @PutMapping("/cart/items/{id}")
    public Result<Void> updateCart(@PathVariable Long id, @Valid @RequestBody CartUpdateRequest req) {
        cartService.update(UserContext.userId(), id, req);
        return Result.ok();
    }

    @DeleteMapping("/cart/items/{id}")
    public Result<Void> deleteCart(@PathVariable Long id) {
        cartService.delete(UserContext.userId(), id);
        return Result.ok();
    }

    @DeleteMapping("/cart")
    public Result<Void> clearCart() {
        cartService.clear(UserContext.userId());
        return Result.ok();
    }

    // ------------------------------------------------------------------ 地址

    @GetMapping("/addresses")
    public Result<List<MallAddress>> addresses() {
        return Result.ok(addressService.list(UserContext.userId()));
    }

    @PostMapping("/addresses")
    public Result<MallAddress> createAddress(@Valid @RequestBody AddressRequest req) {
        return Result.ok(addressService.create(UserContext.userId(), req));
    }

    @PutMapping("/addresses/{id}")
    public Result<MallAddress> updateAddress(@PathVariable Long id, @Valid @RequestBody AddressRequest req) {
        return Result.ok(addressService.update(UserContext.userId(), id, req));
    }

    @DeleteMapping("/addresses/{id}")
    public Result<Void> deleteAddress(@PathVariable Long id) {
        addressService.delete(UserContext.userId(), id);
        return Result.ok();
    }

    @PostMapping("/addresses/{id}/default")
    public Result<Void> setDefaultAddress(@PathVariable Long id) {
        addressService.setDefault(UserContext.userId(), id);
        return Result.ok();
    }

    // ------------------------------------------------------------------ 优惠券

    @GetMapping("/coupons/mine")
    public Result<List<CouponVO>> myCoupons(@RequestParam(required = false) String status) {
        return Result.ok(couponService.myCoupons(UserContext.userId(), status));
    }

    @GetMapping("/coupons/available")
    public Result<List<CouponVO>> availableCoupons(@RequestParam BigDecimal goodsAmount) {
        return Result.ok(couponService.availableCoupons(UserContext.userId(), goodsAmount));
    }

    @PostMapping("/coupons/{templateId}/claim")
    public Result<CouponVO> claimCoupon(@PathVariable Long templateId) {
        return Result.ok(couponService.claim(UserContext.userId(), templateId));
    }

    // ------------------------------------------------------------------ 订单

    @PostMapping("/orders/preview")
    public Result<OrderPreviewVO> preview(@Valid @RequestBody OrderPreviewRequest req) {
        return Result.ok(orderService.preview(UserContext.userId(), req));
    }

    @PostMapping("/orders")
    public Result<OrderDetailVO> createOrder(@Valid @RequestBody OrderCreateRequest req) {
        return Result.ok(orderService.createOrder(UserContext.userId(), req));
    }

    @GetMapping("/orders")
    public Result<PageVO<MallOrder>> orders(@RequestParam(required = false) String status,
                                            @RequestParam(defaultValue = "1") long page,
                                            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(orderService.listOrders(UserContext.userId(), status, page, size));
    }

    @GetMapping("/orders/{orderNo}")
    public Result<OrderDetailVO> orderDetail(@PathVariable String orderNo) {
        return Result.ok(orderService.detail(UserContext.userId(), orderNo));
    }

    @PostMapping("/orders/{orderNo}/cancel")
    public Result<Void> cancelOrder(@PathVariable String orderNo) {
        orderService.cancelOrder(UserContext.userId(), orderNo);
        return Result.ok();
    }

    // ------------------------------------------------------------------ 支付

    @PostMapping("/orders/{orderNo}/pay")
    public Result<PayResultVO> pay(@PathVariable String orderNo, @Valid @RequestBody PayRequest req) {
        return Result.ok(paymentService.prepay(UserContext.userId(), orderNo, req.channel()));
    }

    @PostMapping("/payments/{payNo}/mock-pay")
    public Result<PaymentStatusVO> mockPay(@PathVariable String payNo) {
        paymentService.mockPay(UserContext.userId(), payNo);
        return Result.ok(paymentService.syncPayment(UserContext.userId(), payNo));
    }

    @PostMapping("/payments/{payNo}/sync")
    public Result<PaymentStatusVO> syncPayment(@PathVariable String payNo) {
        return Result.ok(paymentService.syncPayment(UserContext.userId(), payNo));
    }

    // ------------------------------------------------------------------ 履约 / 售后 / 权益

    @PostMapping("/sub-orders/{subOrderNo}/confirm-receive")
    public Result<Void> confirmReceive(@PathVariable String subOrderNo) {
        orderService.confirmReceive(UserContext.userId(), subOrderNo);
        return Result.ok();
    }

    @PostMapping("/sub-orders/{subOrderNo}/refund")
    public Result<MallRefund> applyRefund(@PathVariable String subOrderNo,
                                          @Valid @RequestBody RefundApplyRequest req) {
        return Result.ok(refundService.apply(UserContext.userId(), subOrderNo, req.reason()));
    }

    // ------------------------------------------------------------------ 秒杀

    @GetMapping("/seckill/sessions")
    public Result<List<SeckillSessionVO>> seckillSessions() {
        return Result.ok(seckillService.listUserSessions());
    }

    @GetMapping("/seckill/sessions/{sessionId}")
    public Result<SeckillSessionVO> seckillSession(@PathVariable Long sessionId) {
        return Result.ok(seckillService.getUserSession(sessionId));
    }

    @GetMapping("/seckill/sessions/{sessionId}/path")
    public Result<Map<String, String>> seckillPath(@PathVariable Long sessionId) {
        return Result.ok(Map.of("pathToken", seckillService.path(sessionId)));
    }

    @GetMapping("/captcha")
    public Result<CaptchaVO> captcha() {
        return Result.ok(captchaService.create());
    }

    @PostMapping("/seckill/{sessionId}/{pathToken}/items/{itemId}/order")
    public Result<SeckillOrderResponse> seckillOrder(@PathVariable Long sessionId,
                                                     @PathVariable String pathToken,
                                                     @PathVariable Long itemId,
                                                     @Valid @RequestBody SeckillOrderRequest req,
                                                     HttpServletRequest request) {
        return Result.ok(seckillService.placeOrder(UserContext.userId(), clientIp(request),
                sessionId, pathToken, itemId, req));
    }

    @GetMapping("/seckill/result/{requestId}")
    public Result<SeckillResultVO> seckillResult(@PathVariable String requestId) {
        return Result.ok(seckillService.getResult(requestId));
    }

    private String clientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Real-IP");
        if (ip == null || ip.isBlank()) {
            ip = request.getHeader("X-Forwarded-For");
        }
        if (ip == null || ip.isBlank()) {
            ip = request.getRemoteAddr();
        }
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip;
    }

    @GetMapping("/entitlements/mine")
    public Result<List<MallEntitlement>> entitlements() {
        return Result.ok(entitlementService.listMine(UserContext.userId()));
    }
}
