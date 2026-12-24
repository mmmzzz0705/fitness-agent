<template>
  <div class="app-shell">
    <aside class="sidebar">
      <div class="brand">
        <LogoMark :size="38" />
        <div>
          Fitness Agent
          <small>AI Training OS</small>
        </div>
      </div>
      <div class="nav-label">工作台</div>
      <nav class="nav">
        <router-link v-for="n in NAV" :key="n.to" :to="n.to">
          <span class="ic"><component :is="n.icon" :size="18" :stroke-width="2" /></span>{{ n.label }}
        </router-link>
      </nav>
      <router-link to="/coach" class="coach-btn">
        <span class="coach-ic"><Sparkles :size="17" :stroke-width="2.2" /></span>
        <span class="coach-txt">AI 教练<small>计划 · 分析 · 营养</small></span>
        <ArrowRight :size="16" />
      </router-link>
    </aside>

    <div class="main-wrap">
      <header class="topbar">
        <div class="mobile-brand">
          <LogoMark :size="30" />Fitness Agent
        </div>
        <div class="topbar-left">
          <span class="topbar-crumb">
            <component :is="currentIcon" :size="15" :stroke-width="2" />
            <span>工作台</span>
            <span style="opacity: .45">/</span>
            <b>{{ pageLabel }}</b>
          </span>
        </div>
        <div class="topbar-right">
          <span class="date-pill"><CalendarDays :size="14" :stroke-width="2" />{{ todayLabel }}</span>
          <router-link to="/coach" class="btn sm coach-top">
            <Sparkles :size="15" :stroke-width="2.2" />AI 教练
          </router-link>
          <div class="ava" :title="user?.nickname || user?.username">{{ initials }}</div>
          <button class="btn sm ghost icon-only" title="退出登录" @click="logout">
            <LogOut :size="15" :stroke-width="2" />
          </button>
        </div>
      </header>
      <main class="content">
        <router-view />
      </main>
    </div>

    <nav class="bottom-nav">
      <router-link v-for="n in MOBILE_NAV" :key="n.to" :to="n.to">
        <span class="ic"><component :is="n.icon" :size="19" :stroke-width="2" /></span>{{ n.label }}
      </router-link>
    </nav>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { me } from '../api/auth'
import LogoMark from '../components/LogoMark.vue'
import {
  LayoutDashboard, Dumbbell, ClipboardList, LibraryBig, Apple, Scale,
  ChartNoAxesCombined, Sparkles, LogOut, CalendarDays, ArrowRight,
  Store, Zap, ShoppingCart, Package,
} from 'lucide-vue-next'

const NAV = [
  { to: '/dashboard', label: '概览', icon: LayoutDashboard },
  { to: '/workouts', label: '训练', icon: Dumbbell },
  { to: '/plans', label: '计划', icon: ClipboardList },
  { to: '/exercises', label: '动作库', icon: LibraryBig },
  { to: '/diet', label: '饮食', icon: Apple },
  { to: '/metrics', label: '指标', icon: Scale },
  { to: '/stats', label: '统计', icon: ChartNoAxesCombined },
  { to: '/mall', label: '商城', icon: Store },
  { to: '/seckill', label: '秒杀', icon: Zap },
  { to: '/cart', label: '购物车', icon: ShoppingCart },
  { to: '/orders', label: '订单', icon: Package },
]

const MOBILE_NAV = [
  { to: '/dashboard', label: '概览', icon: LayoutDashboard },
  { to: '/workouts', label: '训练', icon: Dumbbell },
  { to: '/plans', label: '计划', icon: ClipboardList },
  { to: '/exercises', label: '动作', icon: LibraryBig },
  { to: '/diet', label: '饮食', icon: Apple },
  { to: '/coach', label: '教练', icon: Sparkles },
  { to: '/mall', label: '商城', icon: Store },
]

const PAGE_META = {
  dashboard: { label: '概览', icon: LayoutDashboard },
  workouts: { label: '训练', icon: Dumbbell },
  plans: { label: '计划', icon: ClipboardList },
  exercises: { label: '动作库', icon: LibraryBig },
  diet: { label: '饮食', icon: Apple },
  metrics: { label: '指标', icon: Scale },
  stats: { label: '统计', icon: ChartNoAxesCombined },
  coach: { label: 'AI 教练', icon: Sparkles },
  mall: { label: '商城', icon: Store },
  seckill: { label: '秒杀', icon: Zap },
  cart: { label: '购物车', icon: ShoppingCart },
  checkout: { label: '确认订单', icon: ShoppingCart },
  orders: { label: '订单', icon: Package },
  entitlements: { label: '我的权益', icon: Package },
}

const route = useRoute()
const router = useRouter()
const user = ref(JSON.parse(localStorage.getItem('user') || 'null'))

const pageMeta = computed(() => PAGE_META[route.path.split('/')[1]] || PAGE_META.dashboard)
const pageLabel = computed(() => pageMeta.value.label)
const currentIcon = computed(() => pageMeta.value.icon)

const todayLabel = computed(() => {
  const d = new Date()
  const w = ['日', '一', '二', '三', '四', '五', '六'][d.getDay()]
  return `${d.getMonth() + 1} 月 ${d.getDate()} 日 · 周${w}`
})

const initials = computed(() => {
  const n = user.value?.nickname || user.value?.username || 'U'
  return n.slice(0, 2).toUpperCase()
})

onMounted(async () => {
  try {
    user.value = await me()
    localStorage.setItem('user', JSON.stringify(user.value))
  } catch (e) {
    // 401 已由拦截器处理
  }
})

function logout() {
  localStorage.removeItem('token')
  localStorage.removeItem('user')
  router.push('/login')
}
</script>
