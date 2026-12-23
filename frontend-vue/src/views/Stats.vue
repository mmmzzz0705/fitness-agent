<template>
  <div>
    <PageHeader title="统计" subtitle="训练量、肌群分布与个人最佳" :icon="ChartNoAxesCombined" tone="info">
      <div class="seg">
        <button v-for="r in RANGES" :key="r.value" :class="{ on: range === r.value }" @click="changeRange(r.value)">{{ r.label }}</button>
      </div>
    </PageHeader>

    <div class="stat-grid" style="margin-bottom: 16px">
      <div class="hero-card" style="padding: 16px">
        <div class="card-top"><span class="k">训练次数</span><span class="card-ic"><Dumbbell :size="17" /></span></div>
        <div class="v" style="font-size: 22px">{{ overview.workoutCount ?? '-' }}</div>
      </div>
      <div class="hero-card" style="padding: 16px">
        <div class="card-top"><span class="k">总容量 (kg)</span><span class="card-ic green"><Weight :size="17" /></span></div>
        <div class="v" style="font-size: 22px">{{ fmtNum(overview.totalVolume) }}</div>
      </div>
      <div class="hero-card" style="padding: 16px">
        <div class="card-top"><span class="k">总时长 (分钟)</span><span class="card-ic blue"><Clock :size="17" /></span></div>
        <div class="v" style="font-size: 22px">{{ overview.totalDurationMin ?? '-' }}</div>
      </div>
      <div class="hero-card" style="padding: 16px">
        <div class="card-top"><span class="k">总组数</span><span class="card-ic violet"><Layers :size="17" /></span></div>
        <div class="v" style="font-size: 22px">{{ overview.totalSets ?? '-' }}</div>
      </div>
    </div>

    <div class="panel">
      <h3><ChartColumn :size="17" />训练容量趋势 (kg)</h3>
      <div ref="volumeEl" style="height: 300px"></div>
      <div v-if="!volume.length" class="empty"><span class="ic"><ChartColumn :size="34" :stroke-width="1.5" /></span>暂无数据</div>
    </div>

    <div class="panel">
      <h3><PieChart :size="17" />肌群分布（容量）</h3>
      <div ref="muscleEl" style="height: 300px"></div>
      <div v-if="!muscles.length" class="empty"><span class="ic"><PieChart :size="34" :stroke-width="1.5" /></span>暂无数据</div>
    </div>

    <div class="panel">
      <div class="row between" style="margin-bottom: 8px">
        <h3 style="margin: 0"><TrendingUp :size="17" />动作进度（1RM 估算）</h3>
        <select v-if="prs.length" class="input" style="width: 240px" v-model="historyExerciseId" @change="loadHistory">
          <option v-for="p in prs" :key="p.exerciseId" :value="p.exerciseId">{{ p.name }}</option>
        </select>
      </div>
      <div ref="historyEl" style="height: 280px"></div>
      <div v-if="!history.length" class="empty"><span class="ic"><TrendingUp :size="34" :stroke-width="1.5" /></span>还没有该动作的历史数据</div>
    </div>

    <div class="panel">
      <h3><Trophy :size="17" />个人最佳 (PR)</h3>
      <div v-if="!prs.length" class="empty"><span class="ic"><Trophy :size="34" :stroke-width="1.5" /></span>还没有完成过训练</div>
      <div v-else class="table-wrap">
        <table class="table">
          <thead><tr><th>动作</th><th>最佳重量 (kg)</th><th>次数</th><th>1RM 估算 (kg)</th><th>日期</th></tr></thead>
          <tbody>
            <tr v-for="p in prs" :key="p.exerciseId">
              <td><b>{{ p.name }}</b></td>
              <td>{{ p.weightKg }}</td>
              <td>{{ p.reps }}</td>
              <td><b style="color: var(--primary)">{{ p.est1rm ?? '-' }}</b></td>
              <td class="muted">{{ p.date }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted, onBeforeUnmount, nextTick } from 'vue'
import * as echarts from 'echarts'
import { getOverview, getVolume, getMuscleDistribution, getPr, getExerciseHistory } from '../api/stats'
import PageHeader from '../components/PageHeader.vue'
import {
  ChartNoAxesCombined, Dumbbell, Weight, Clock, Layers, ChartColumn, PieChart, TrendingUp, Trophy,
} from 'lucide-vue-next'

const RANGES = [
  { value: '7d', label: '近 7 天' },
  { value: '30d', label: '近 30 天' },
  { value: '90d', label: '近 90 天' },
  { value: 'all', label: '全部' },
]

const range = ref('30d')
const overview = ref({})
const volume = ref([])
const muscles = ref([])
const prs = ref([])
const volumeEl = ref(null)
const muscleEl = ref(null)
const historyEl = ref(null)
const historyExerciseId = ref(null)
const history = ref([])
let volumeChart = null
let muscleChart = null
let historyChart = null

const fmtNum = (v) => (v == null ? '-' : Number(v).toFixed(0))

function renderVolume() {
  if (!volumeEl.value) return
  if (!volumeChart) volumeChart = echarts.init(volumeEl.value)
  volumeChart.setOption({
    tooltip: { trigger: 'axis', renderMode: 'richText' },
    grid: { left: 48, right: 16, top: 16, bottom: 28 },
    xAxis: { type: 'category', data: volume.value.map((v) => v.date), axisLine: { lineStyle: { color: '#EAECF0' } }, axisLabel: { color: '#98A2B3' } },
    yAxis: { type: 'value', axisLabel: { color: '#98A2B3' }, splitLine: { lineStyle: { color: '#F2F4F7' } } },
    series: [{
      type: 'bar',
      data: volume.value.map((v) => Number(v.volume)),
      itemStyle: { color: '#FF5A1F', borderRadius: [6, 6, 2, 2] },
      barMaxWidth: 28,
    }],
  })
}

function renderMuscle() {
  if (!muscleEl.value) return
  if (!muscleChart) muscleChart = echarts.init(muscleEl.value)
  const palette = ['#FF5A1F', '#2E90FA', '#12B76A', '#F79009', '#7A5AF8', '#F04438', '#0E9384', '#98A2B3']
  muscleChart.setOption({
    tooltip: { trigger: 'item', renderMode: 'richText', formatter: '{b}: {c} kg ({d}%)' },
    legend: { bottom: 0, textStyle: { color: '#475467', fontSize: 11 } },
    color: palette,
    series: [{
      type: 'pie',
      radius: ['42%', '68%'],
      center: ['50%', '44%'],
      itemStyle: { borderColor: '#fff', borderWidth: 2 },
      label: { show: false },
      data: muscles.value.map((m) => ({ name: m.muscle, value: Number(m.volume) })),
    }],
  })
}

function renderHistory() {
  if (!historyEl.value) return
  if (!historyChart) historyChart = echarts.init(historyEl.value)
  historyChart.setOption({
    tooltip: { trigger: 'axis', renderMode: 'richText' },
    legend: { data: ['1RM 估算', '最大重量'], top: 0 },
    grid: { left: 48, right: 20, top: 36, bottom: 28 },
    xAxis: { type: 'category', data: history.value.map((h) => h.date), axisLine: { lineStyle: { color: '#EAECF0' } }, axisLabel: { color: '#98A2B3' } },
    yAxis: { type: 'value', scale: true, axisLabel: { color: '#98A2B3' }, splitLine: { lineStyle: { color: '#F2F4F7' } } },
    series: [
      { name: '1RM 估算', type: 'line', smooth: true, symbolSize: 6, data: history.value.map((h) => Number(h.est1rm)), itemStyle: { color: '#FF5A1F' }, areaStyle: { color: 'rgba(255,90,31,.08)' } },
      { name: '最大重量', type: 'line', smooth: true, symbolSize: 6, data: history.value.map((h) => Number(h.maxWeight)), itemStyle: { color: '#2E90FA' } },
    ],
  })
}

async function loadHistory() {
  if (!historyExerciseId.value) {
    history.value = []
    return
  }
  history.value = await getExerciseHistory(historyExerciseId.value)
  await nextTick()
  renderHistory()
}

async function load() {
  const [ov, vol, mus, pr] = await Promise.all([
    getOverview(range.value),
    getVolume(range.value),
    getMuscleDistribution(range.value),
    getPr(),
  ])
  overview.value = ov
  volume.value = vol
  muscles.value = mus
  prs.value = pr
  if (prs.value.length && !prs.value.find((p) => p.exerciseId === historyExerciseId.value)) {
    historyExerciseId.value = prs.value[0].exerciseId
  }
  await nextTick()
  renderVolume()
  renderMuscle()
  await loadHistory()
}

function changeRange(v) {
  range.value = v
  load()
}

function onResize() {
  volumeChart?.resize()
  muscleChart?.resize()
  historyChart?.resize()
}

onMounted(() => {
  load()
  window.addEventListener('resize', onResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  volumeChart?.dispose()
  muscleChart?.dispose()
  historyChart?.dispose()
})
</script>
