import { createRouter, createWebHistory } from 'vue-router'
import { isTokenValid } from '../utils/auth'

const Login = () => import('../views/Login.vue')
const Register = () => import('../views/Register.vue')
const Layout = () => import('../views/Layout.vue')
const Home = () => import('../views/Home.vue')
const WorkoutList = () => import('../views/WorkoutList.vue')
const WorkoutDetail = () => import('../views/WorkoutDetail.vue')
const Exercises = () => import('../views/Exercises.vue')
const Plans = () => import('../views/Plans.vue')
const Diet = () => import('../views/Diet.vue')
const Metrics = () => import('../views/Metrics.vue')
const Stats = () => import('../views/Stats.vue')
const Coach = () => import('../views/Coach.vue')
const NotFound = () => import('../views/NotFound.vue')
const Mall = () => import('../views/Mall.vue')
const MallProduct = () => import('../views/MallProduct.vue')
const Seckill = () => import('../views/Seckill.vue')
const Cart = () => import('../views/Cart.vue')
const Checkout = () => import('../views/Checkout.vue')
const Orders = () => import('../views/Orders.vue')
const OrderDetail = () => import('../views/OrderDetail.vue')
const Entitlements = () => import('../views/Entitlements.vue')

const routes = [
  { path: '/login', component: Login },
  { path: '/register', component: Register },
  {
    path: '/',
    component: Layout,
    meta: { requiresAuth: true },
    redirect: '/dashboard',
    children: [
      { path: 'dashboard', component: Home },
      { path: 'workouts', component: WorkoutList },
      { path: 'workouts/:id', component: WorkoutDetail },
      { path: 'exercises', component: Exercises },
      { path: 'plans', component: Plans },
      { path: 'diet', component: Diet },
      { path: 'metrics', component: Metrics },
      { path: 'stats', component: Stats },
      { path: 'coach', component: Coach },
      { path: 'mall', component: Mall },
      { path: 'mall/product/:id', component: MallProduct },
      { path: 'seckill', component: Seckill },
      { path: 'cart', component: Cart },
      { path: 'checkout', component: Checkout },
      { path: 'orders', component: Orders },
      { path: 'orders/:orderNo', component: OrderDetail },
      { path: 'entitlements', component: Entitlements },
    ],
  },
  { path: '/:pathMatch(.*)*', component: NotFound },
]

const router = createRouter({ history: createWebHistory(), routes })

router.beforeEach((to) => {
  const authed = isTokenValid(localStorage.getItem('token'))
  if (to.meta.requiresAuth && !authed) {
    if (localStorage.getItem('token')) {
      localStorage.removeItem('token')
      localStorage.removeItem('user')
    }
    return '/login'
  }
  if ((to.path === '/login' || to.path === '/register') && authed) return '/dashboard'
  return true
})

export default router
