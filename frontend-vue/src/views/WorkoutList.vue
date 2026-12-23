<template>
  <div>
    <PageHeader title="训练记录" :subtitle="`共 ${total} 次训练 · 每一次记录都算数`" :icon="Dumbbell">
      <div class="row" style="gap: 10px">
        <div class="seg">
          <button :class="{ on: mode === 'list' }" @click="switchMode('list')"><List :size="13" style="vertical-align: -2px; margin-right: 3px" />列表</button>
          <button :class="{ on: mode === 'calendar' }" @click="switchMode('calendar')"><CalendarDays :size="13" style="vertical-align: -2px; margin-right: 3px" />日历</button>
        </div>
        <button class="btn" :disabled="starting" @click="startWorkout">
          <Play :size="14" fill="currentColor" :stroke-width="1.5" />{{ starting ? '创建中...' : '开始训练' }}
        </button>
      </div>
    </PageHeader>

    <!-- 列表模式 -->
    <template v-if="mode === 'list'">
      <div v-if="loading" class="panel" style="padding: 16px 18px">
        <div v-for="i in 4" :key="i" class="skeleton" style="height: 44px; margin-bottom: 10px"></div>
      </div>
      <div v-else class="panel" style="padding: 8px 18px">
        <div v-if="!list.length" class="empty"><span class="ic"><Dumbbell :size="34" :stroke-width="1.5" /></span>还没有训练记录，点右上角「开始训练」</div>
        <div v-else class="list">
          <div v-for="w in list" :key="w.id" class="li" @click="$router.push(`/workouts/${w.id}`)">
            <span class="dot"><Dumbbell :size="17" :stroke-width="2" /></span>
            <div class="m">
              <b>{{ w.name }}</b>
              <span>{{ fmtTime(w.startedAt) }} · {{ w.durationMin ?? '-' }} 分钟</span>
            </div>
            <div class="r">
              {{ w.totalVolume ?? '-' }} kg
              <span class="tag" :class="w.status === 'FINISHED' ? 'g' : ''" style="margin-left: 6px">{{ w.status === 'FINISHED' ? '完成' : '进行中' }}</span>
            </div>
            <button class="btn sm danger" @click.stop="remove(w.id)">删</button>
          </div>
        </div>
      </div>
      <div class="row" style="justify-content: center">
        <button class="btn ghost sm" :disabled="page <= 1" @click="go(page - 1)">上一页</button>
        <span class="muted">第 {{ page }} / {{ Math.max(1, Math.ceil(total / size)) }} 页</span>
        <button class="btn ghost sm" :disabled="page * size >= total" @click="go(page + 1)">下一页</button>
      </div>
    </template>

    <!-- 日历模式 -->
    <template v-else>
      <div class="panel">
        <div class="row between" style="margin-bottom: 12px">
          <button class="btn ghost sm" @click="shiftMonth(-1)"><ChevronLeft :size="14" />上月</button>
          <b>{{ calYear }} 年 {{ calMonth + 1 }} 月</b>
          <button class="btn ghost sm" @click="shiftMonth(1)">下月<ChevronRight :size="14" /></button>
        </div>
        <div class="cal-grid">
          <div v-for="d in WEEK_HEAD" :key="d" class="cal-head">{{ d }}</div>
          <div
            v-for="(cell, i) in cells"
            :key="i"
            class="cal-cell"
            :class="{ empty: !cell, selected: cell && cell.date === selectedDate, today: cell && cell.date === todayStr }"
            @click="cell && (selectedDate = cell.date)"
          >
            <template v-if="cell">
              <span class="cal-day">{{ cell.day }}</span>
              <span v-if="calMap[cell.date]?.length" class="cal-dot"></span>
            </template>
          </div>
        </div>
      </div>

      <div class="panel" style="padding: 8px 18px">
        <div class="muted" style="padding: 10px 4px 4px">{{ selectedDate || '选择日期查看当天训练' }}</div>
        <div v-if="selectedDate && !(calMap[selectedDate] || []).length" class="empty" style="padding: 16px">这一天没有训练记录</div>
        <div v-for="w in calMap[selectedDate] || []" :key="w.id" class="li" @click="$router.push(`/workouts/${w.id}`)">
          <span class="dot"><Dumbbell :size="17" :stroke-width="2" /></span>
          <div class="m">
            <b>{{ w.name }}</b>
            <span>{{ fmtTime(w.startedAt) }} · {{ w.durationMin ?? '-' }} 分钟</span>
          </div>
          <div class="r">{{ w.totalVolume ?? '-' }} kg</div>
        </div>
      </div>
    </template>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { listWorkouts, createWorkout, deleteWorkout } from '../api/workout'
import PageHeader from '../components/PageHeader.vue'
import { Dumbbell, Play, List, CalendarDays, ChevronLeft, ChevronRight } from 'lucide-vue-next'

const router = useRouter()
const mode = ref('list')
const list = ref([])
const total = ref(0)
const page = ref(1)
const size = 10
const starting = ref(false)
const loading = ref(true)

const WEEK_HEAD = ['一', '二', '三', '四', '五', '六', '日']
const todayStr = (() => {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
})()

const calYear = ref(new Date().getFullYear())
const calMonth = ref(new Date().getMonth())
const calMap = ref({})
const selectedDate = ref(todayStr)

const pad = (n) => String(n).padStart(2, '0')
const fmtDate = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
const fmtTime = (s) => (s ? s.replace('T', ' ').slice(0, 16) : '-')

const cells = computed(() => {
  const first = new Date(calYear.value, calMonth.value, 1)
  const daysInMonth = new Date(calYear.value, calMonth.value + 1, 0).getDate()
  const lead = (first.getDay() + 6) % 7 // 周一为一周第一天
  const arr = []
  for (let i = 0; i < lead; i++) arr.push(null)
  for (let d = 1; d <= daysInMonth; d++) {
    arr.push({ day: d, date: `${calYear.value}-${pad(calMonth.value + 1)}-${pad(d)}` })
  }
  return arr
})

async function load() {
  loading.value = true
  try {
    const data = await listWorkouts({ page: page.value, size })
    list.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}

async function loadCalendar() {
  const from = fmtDate(new Date(calYear.value, calMonth.value, 1))
  const to = fmtDate(new Date(calYear.value, calMonth.value + 1, 0))
  const data = await listWorkouts({ from, to, page: 1, size: 100 })
  const map = {}
  for (const w of data.list) {
    const key = (w.startedAt || '').slice(0, 10)
    if (!map[key]) map[key] = []
    map[key].push(w)
  }
  calMap.value = map
}

function switchMode(m) {
  mode.value = m
  if (m === 'calendar') loadCalendar()
}

function shiftMonth(delta) {
  const d = new Date(calYear.value, calMonth.value + delta, 1)
  calYear.value = d.getFullYear()
  calMonth.value = d.getMonth()
  loadCalendar()
}

function go(p) {
  page.value = p
  load()
}

async function startWorkout() {
  starting.value = true
  try {
    const w = await createWorkout({ name: '训练' })
    router.push(`/workouts/${w.id}`)
  } finally {
    starting.value = false
  }
}

async function remove(id) {
  if (!confirm('确定删除这条训练记录？')) return
  await deleteWorkout(id)
  load()
}

onMounted(load)
</script>

<style scoped>
.cal-grid {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 6px;
}
.cal-head {
  text-align: center;
  font-size: 12px;
  color: var(--ink-3);
  padding: 4px 0;
}
.cal-cell {
  height: 52px;
  border-radius: 10px;
  background: var(--surface-2);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  cursor: pointer;
  position: relative;
  font-size: 13px;
}
.cal-cell.empty { background: transparent; cursor: default; }
.cal-cell:hover:not(.empty) { background: var(--primary-soft); }
.cal-cell.selected { outline: 2px solid var(--primary); }
.cal-cell.today .cal-day { color: var(--primary); font-weight: 700; }
.cal-dot { width: 6px; height: 6px; border-radius: 50%; background: var(--primary); }
@media (max-width: 900px) {
  .cal-cell { height: 44px; }
}
</style>
