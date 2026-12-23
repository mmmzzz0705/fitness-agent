<template>
  <div>
    <div class="page-head">
      <div class="page-head-left">
        <div class="page-icon tone-warn"><Sun :size="21" :stroke-width="2.1" /></div>
        <div>
          <h2 class="page-title">{{ greeting }}，{{ user?.nickname || user?.username }}</h2>
          <div class="page-sub">{{ todayLabel }} · 今天也要认真训练</div>
        </div>
      </div>
      <div class="page-actions">
        <router-link to="/coach" class="btn ghost sm">
          <Sparkles :size="15" :stroke-width="2.2" />问问 AI 教练
        </router-link>
      </div>
    </div>

    <div v-if="loading" class="hero-grid">
      <div v-for="i in 3" :key="i" class="skeleton sk-card" style="margin: 0"></div>
    </div>
    <div v-else class="hero-grid">
      <div class="hero-card primary-card">
        <div class="card-top">
          <span class="k">今日训练</span>
          <span class="card-ic"><Dumbbell :size="19" :stroke-width="2.2" /></span>
        </div>
        <div class="v">
          {{ inProgress ? '训练进行中' : (lastWorkout ? lastWorkout.name : '还没有训练') }}
          <small v-if="lastWorkout">上次 {{ relTime(lastWorkout.startedAt) }}</small>
        </div>
        <div class="d">
          <template v-if="lastWorkout">容量 {{ fmtNum(lastWorkout.totalVolume) }} kg · {{ lastWorkout.durationMin ?? '-' }} 分钟</template>
          <template v-else>从一次训练开始，记录每一组</template>
        </div>
        <div class="cta-row">
          <span class="d" style="margin: 0">{{ inProgress ? '继续完成今天的训练' : '准备好就开始' }}</span>
          <button class="btn" :disabled="starting" @click="startWorkout">
            <Play :size="15" fill="currentColor" :stroke-width="1.5" />
            {{ inProgress ? '继续训练' : (starting ? '创建中...' : '开始训练') }}
          </button>
        </div>
      </div>

      <div class="hero-card">
        <div class="card-top">
          <span class="k">今日热量</span>
          <span class="card-ic green"><Flame :size="19" :stroke-width="2.2" /></span>
        </div>
        <div class="v">{{ fmtNum(diet.calories) }} <small>/ {{ targets.calories }} kcal</small></div>
        <div class="d" :style="remaining >= 0 ? 'color:var(--success)' : 'color:var(--danger)'">
          {{ remaining >= 0 ? '还剩 ' + remaining + ' kcal' : '超出 ' + (-remaining) + ' kcal' }}
          · 蛋白质 {{ fmtNum(diet.proteinG) }} / {{ targets.proteinG }} g
        </div>
        <div class="cta-row">
          <div class="bar" style="flex:1;height:7px;border-radius:999px;background:#F1F3F7;overflow:hidden">
            <i :style="{ display: 'block', height: '100%', width: Math.min(100, pct) + '%', background: pct >= 100 ? 'var(--danger)' : 'linear-gradient(90deg,var(--primary-2),var(--primary))', borderRadius: '999px' }"></i>
          </div>
          <router-link to="/diet" class="btn soft sm"><Plus :size="14" />记一笔</router-link>
        </div>
      </div>

      <div class="hero-card">
        <div class="card-top">
          <span class="k">体重</span>
          <span class="card-ic blue"><Scale :size="19" :stroke-width="2.2" /></span>
        </div>
        <div class="v">{{ metric ? metric.weightKg : '-' }} <small>kg</small></div>
        <div class="d">{{ metric ? '记录于 ' + metric.recordDate + (metric.bodyFatPct ? ' · 体脂 ' + metric.bodyFatPct + '%' : '') : '还没有记录' }}</div>
        <div class="cta-row">
          <span class="d" style="margin: 0">坚持记录，趋势更清晰</span>
          <router-link to="/metrics" class="btn ghost sm"><Ruler :size="14" />记录</router-link>
        </div>
      </div>
    </div>

    <div class="row" style="align-items: stretch; gap: 16px">
      <div class="panel" style="flex: 1.5; min-width: 280px">
        <div class="row between">
          <h3 style="margin: 0"><ChartColumn :size="17" />本周训练容量 (kg)</h3>
          <span class="muted">共 {{ fmtNum(weekTotal) }} kg</span>
        </div>
        <div class="bars">
          <div v-for="d in week" :key="d.date" class="b" :class="{ on: d.date === todayStr }">
            <i :style="{ height: d.h + '%' }"></i>
            <em>{{ d.label }}</em>
          </div>
        </div>
      </div>

      <div class="panel" style="flex: 1; min-width: 280px">
        <h3><History :size="17" />最近训练</h3>
        <div v-if="!workouts.length" class="empty">
          <span class="ic"><Dumbbell :size="34" :stroke-width="1.5" /></span>
          <div>还没有训练记录</div>
        </div>
        <div v-else class="list">
          <div v-for="w in workouts" :key="w.id" class="li" @click="$router.push(`/workouts/${w.id}`)">
            <span class="dot"><Dumbbell :size="17" :stroke-width="2" /></span>
            <div class="m">
              <b>{{ w.name }}</b>
              <span>{{ fmtTime(w.startedAt) }} · {{ w.durationMin ?? '-' }} 分钟</span>
            </div>
            <div class="r">
              {{ fmtNum(w.totalVolume) }} kg
              <span class="tag" :class="w.status === 'FINISHED' ? 'g' : ''" style="margin-left: 6px">{{ w.status === 'FINISHED' ? '完成' : '进行中' }}</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <div class="only-mobile quick-links">
      <router-link to="/exercises" class="btn ghost"><LibraryBig :size="15" />动作库</router-link>
      <router-link to="/metrics" class="btn ghost"><Scale :size="15" />身体指标</router-link>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { getVolume } from '../api/stats'
import { listWorkouts, createWorkout } from '../api/workout'
import { getDietSummary } from '../api/diet'
import { listMetrics } from '../api/metric'
import { getProfile } from '../api/profile'
import {
  Sun, Sparkles, Dumbbell, Flame, Scale, Play, Plus, Ruler,
  ChartColumn, History, LibraryBig,
} from 'lucide-vue-next'

const router = useRouter()
const user = ref(JSON.parse(localStorage.getItem('user') || 'null'))
const workouts = ref([])
const inProgress = ref(null)
const lastWorkout = ref(null)
const diet = ref({ calories: 0, proteinG: 0 })
const metric = ref(null)
const week = ref([])
const starting = ref(false)
const loading = ref(true)
const targets = reactive({ calories: 2200, proteinG: 150 })

const pad = (n) => String(n).padStart(2, '0')
const fmtDate = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
const todayStr = fmtDate(new Date())
const WEEK_LABELS = ['日', '一', '二', '三', '四', '五', '六']

const greeting = computed(() => {
  const h = new Date().getHours()
  return h < 6 ? '夜深了' : h < 12 ? '早上好' : h < 18 ? '下午好' : '晚上好'
})
const todayLabel = computed(() => {
  const d = new Date()
  return `${d.getMonth() + 1} 月 ${d.getDate()} 日 · 周${WEEK_LABELS[d.getDay()]}`
})
const remaining = computed(() => Math.round(targets.calories - Number(diet.value.calories || 0)))
const pct = computed(() => Math.min(100, Math.round((Number(diet.value.calories || 0) / targets.calories) * 100)))
const weekTotal = computed(() => week.value.reduce((s, d) => s + d.volume, 0))

const fmtNum = (v) => (v == null ? '-' : Number(v).toFixed(0))
const fmtTime = (s) => (s ? s.replace('T', ' ').slice(5, 16) : '-')
const relTime = (s) => {
  if (!s) return ''
  const diff = Math.floor((Date.now() - new Date(s).getTime()) / 86400000)
  return diff <= 0 ? '今天' : diff === 1 ? '昨天' : `${diff} 天前`
}

function buildWeek(vol) {
  const map = Object.fromEntries(vol.map((v) => [v.date, Number(v.volume || 0)]))
  const days = []
  for (let i = 6; i >= 0; i--) {
    const d = new Date()
    d.setDate(d.getDate() - i)
    const key = fmtDate(d)
    days.push({ date: key, label: WEEK_LABELS[d.getDay()], volume: map[key] || 0 })
  }
  const max = Math.max(...days.map((d) => d.volume), 1)
  return days.map((d) => ({ ...d, h: Math.max(3, Math.round((d.volume / max) * 100)) }))
}

async function load() {
  loading.value = true
  try {
    await loadData()
  } finally {
    loading.value = false
  }
}

async function loadData() {
  const [wl, ds, ms, vol, profile] = await Promise.all([
    listWorkouts({ page: 1, size: 5 }),
    getDietSummary(todayStr),
    listMetrics(),
    getVolume('7d'),
    getProfile().catch(() => ({})),
  ])
  if (profile.dailyCalories) targets.calories = profile.dailyCalories
  if (profile.proteinG) targets.proteinG = profile.proteinG
  workouts.value = wl.list
  inProgress.value = wl.list.find((w) => w.status === 'IN_PROGRESS') || null
  lastWorkout.value = wl.list.find((w) => w.status === 'FINISHED') || null
  diet.value = ds
  metric.value = ms.length ? ms[ms.length - 1] : null
  week.value = buildWeek(vol)
}

async function startWorkout() {
  if (inProgress.value) {
    router.push(`/workouts/${inProgress.value.id}`)
    return
  }
  starting.value = true
  try {
    const w = await createWorkout({ name: '训练' })
    router.push(`/workouts/${w.id}`)
  } finally {
    starting.value = false
  }
}

onMounted(load)
</script>
