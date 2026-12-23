<template>
  <div class="app-shell">
    <aside class="sidebar">
      <div class="brand"><i>F</i>Fitness Agent</div>
      <nav class="nav">
        <router-link to="/dashboard"><span class="ic">◎</span>概览</router-link>
        <router-link to="/workouts"><span class="ic">▤</span>训练</router-link>
        <router-link to="/plans"><span class="ic">◫</span>计划</router-link>
        <router-link to="/exercises"><span class="ic">⌗</span>动作库</router-link>
        <router-link to="/diet"><span class="ic">◐</span>饮食</router-link>
        <router-link to="/metrics"><span class="ic">◔</span>指标</router-link>
        <router-link to="/stats"><span class="ic">◪</span>统计</router-link>
      </nav>
      <router-link to="/coach" class="coach-btn">✦ AI 教练 <span>M3</span></router-link>
    </aside>

    <div class="main-wrap">
      <header class="topbar">
        <div class="mobile-brand"><i>F</i>Fitness Agent</div>
        <div class="topbar-right">
          <router-link to="/coach" class="btn ghost sm coach-top">✦ AI 教练</router-link>
          <div class="ava">{{ initials }}</div>
          <button class="btn ghost sm" @click="logout">退出</button>
        </div>
      </header>
      <main class="content">
        <router-view />
      </main>
    </div>

    <nav class="bottom-nav">
      <router-link to="/dashboard"><span class="ic">◎</span>概览</router-link>
      <router-link to="/workouts"><span class="ic">▤</span>训练</router-link>
      <router-link to="/plans"><span class="ic">◫</span>计划</router-link>
      <router-link to="/diet"><span class="ic">◐</span>饮食</router-link>
      <router-link to="/stats"><span class="ic">◪</span>统计</router-link>
    </nav>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { me } from '../api/auth'

const router = useRouter()
const user = ref(JSON.parse(localStorage.getItem('user') || 'null'))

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
