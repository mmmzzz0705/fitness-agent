import { createRouter, createWebHistory } from 'vue-router'

const routes = [
  { path: '/login', component: () => import('../views/Login.vue') },
  {
    path: '/',
    component: () => import('../views/Layout.vue'),
    redirect: '/products',
    children: [
      { path: 'categories', component: () => import('../views/Categories.vue'), meta: { title: '分类管理' } },
      { path: 'products', component: () => import('../views/Products.vue'), meta: { title: '商品管理' } },
      { path: 'seckill', component: () => import('../views/Seckill.vue'), meta: { title: '秒杀管理' } },
      { path: 'coupons', component: () => import('../views/Coupons.vue'), meta: { title: '优惠券' } },
      { path: 'orders', component: () => import('../views/Orders.vue'), meta: { title: '订单管理' } },
      { path: 'refunds', component: () => import('../views/Refunds.vue'), meta: { title: '退款审核' } },
      { path: 'risk', component: () => import('../views/Risk.vue'), meta: { title: '风控黑名单' } },
    ],
  },
  { path: '/:pathMatch(.*)*', redirect: '/products' },
]

const router = createRouter({ history: createWebHistory(), routes })

router.beforeEach((to) => {
  const token = localStorage.getItem('admin_token')
  if (to.path !== '/login' && !token) return '/login'
  if (to.path === '/login' && token) return '/products'
  return true
})

export default router
