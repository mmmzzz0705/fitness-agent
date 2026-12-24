import http from './http'

export const login = (data) => http.post('/auth/login', data)
export const me = () => http.get('/auth/me')

export const listCategories = () => http.get('/admin/mall/categories')
export const createCategory = (data) => http.post('/admin/mall/categories', data)
export const updateCategory = (id, data) => http.put(`/admin/mall/categories/${id}`, data)
export const deleteCategory = (id) => http.delete(`/admin/mall/categories/${id}`)

export const listProducts = (params) => http.get('/admin/mall/products', { params })
export const getProduct = (id) => http.get(`/admin/mall/products/${id}`)
export const createProduct = (data) => http.post('/admin/mall/products', data)
export const updateProduct = (id, data) => http.put(`/admin/mall/products/${id}`, data)
export const offShelfProduct = (id) => http.delete(`/admin/mall/products/${id}`)

export const listCoupons = () => http.get('/admin/mall/coupon-templates')
export const createCoupon = (data) => http.post('/admin/mall/coupon-templates', data)
export const updateCoupon = (id, data) => http.put(`/admin/mall/coupon-templates/${id}`, data)

export const listSeckill = () => http.get('/admin/mall/seckill/sessions')
export const createSeckill = (data) => http.post('/admin/mall/seckill/sessions', data)
export const updateSeckill = (id, data) => http.put(`/admin/mall/seckill/sessions/${id}`, data)
export const preheatSeckill = (itemId) => http.post(`/admin/mall/seckill/items/${itemId}/preheat`)

export const listOrders = (params) => http.get('/admin/mall/orders', { params })
export const getOrder = (orderNo) => http.get(`/admin/mall/orders/${orderNo}`)
export const shipOrder = (subOrderNo, trackingNo) =>
  http.post(`/admin/mall/sub-orders/${subOrderNo}/ship`, { trackingNo })

export const listRefunds = (params) => http.get('/admin/mall/refunds', { params })
export const approveRefund = (refundNo) => http.post(`/admin/mall/refunds/${refundNo}/approve`)
export const rejectRefund = (refundNo, reason) =>
  http.post(`/admin/mall/refunds/${refundNo}/reject`, { reason })

export const listBlacklist = (type) => http.get('/admin/mall/risk/blacklist', { params: { type } })
export const addBlacklist = (data) => http.post('/admin/mall/risk/blacklist', data)
export const removeBlacklist = (type, value) => http.delete('/admin/mall/risk/blacklist', { params: { type, value } })
