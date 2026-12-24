import http from './http'

// 商品
export const getCategories = () => http.get('/mall/categories')
export const getProducts = (params) => http.get('/mall/products', { params })
export const getProduct = (id) => http.get(`/mall/products/${id}`)

// 购物车
export const getCart = () => http.get('/mall/cart')
export const addCartItem = (data) => http.post('/mall/cart/items', data)
export const updateCartItem = (id, data) => http.put(`/mall/cart/items/${id}`, data)
export const deleteCartItem = (id) => http.delete(`/mall/cart/items/${id}`)
export const clearCart = () => http.delete('/mall/cart')

// 地址
export const getAddresses = () => http.get('/mall/addresses')
export const createAddress = (data) => http.post('/mall/addresses', data)
export const updateAddress = (id, data) => http.put(`/mall/addresses/${id}`, data)
export const deleteAddress = (id) => http.delete(`/mall/addresses/${id}`)
export const setDefaultAddress = (id) => http.post(`/mall/addresses/${id}/default`)

// 优惠券
export const getMyCoupons = (status) => http.get('/mall/coupons/mine', { params: status ? { status } : {} })
export const getAvailableCoupons = (goodsAmount) => http.get('/mall/coupons/available', { params: { goodsAmount } })
export const claimCoupon = (templateId) => http.post(`/mall/coupons/${templateId}/claim`)

// 订单
export const previewOrder = (data) => http.post('/mall/orders/preview', data)
export const createOrder = (data) => http.post('/mall/orders', data)
export const getOrders = (params) => http.get('/mall/orders', { params })
export const getOrder = (orderNo) => http.get(`/mall/orders/${orderNo}`)
export const cancelOrder = (orderNo) => http.post(`/mall/orders/${orderNo}/cancel`)
export const payOrder = (orderNo, channel) => http.post(`/mall/orders/${orderNo}/pay`, { channel })
export const mockPay = (payNo) => http.post(`/mall/payments/${payNo}/mock-pay`)
export const syncPayment = (payNo) => http.post(`/mall/payments/${payNo}/sync`)
export const confirmReceive = (subOrderNo) => http.post(`/mall/sub-orders/${subOrderNo}/confirm-receive`)
export const applyRefund = (subOrderNo, reason) => http.post(`/mall/sub-orders/${subOrderNo}/refund`, { reason })
export const getEntitlements = () => http.get('/mall/entitlements/mine')

// 秒杀
export const getSeckillSessions = () => http.get('/mall/seckill/sessions')
export const getSeckillSession = (id) => http.get(`/mall/seckill/sessions/${id}`)
export const getSeckillPath = (id) => http.get(`/mall/seckill/sessions/${id}/path`)
export const getCaptcha = () => http.get('/mall/captcha')
export const seckillOrder = (sessionId, pathToken, itemId, data) =>
  http.post(`/mall/seckill/${sessionId}/${pathToken}/items/${itemId}/order`, data)
export const getSeckillResult = (requestId) => http.get(`/mall/seckill/result/${requestId}`)
