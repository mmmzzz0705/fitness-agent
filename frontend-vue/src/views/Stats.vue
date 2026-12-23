<template>
  <div>
    <div class="row between" style="margin-bottom: 16px">
      <div>
        <h2 style="font-size: 20px; margin: 0">统计</h2>
        <div class="muted">训练量、肌群分布与个人最佳</div>
      </div>
      <div class="seg">
        <button v-for="r in RANGES" :key="r.value" :class="{ on: range === r.value }" @click="changeRange(r.value)">{{ r.label }}</button>
      </div>
    </div>

    <div class="stat-grid" style="margin-bottom: 16px">
      <div class="hero-card" style="padding: 16px">
        <div class="k">训练次数</div>
        <div class="v" style="font-size: 22px">{{ overview.workoutCount ?? '-' }}</div>
      </div>
      <div class="hero-card" style="padding: 16px">
        <div class="k">总容量 (kg)</div>
        <div class="v" style="font-size: 22px">{{ fmtNum(overview.totalVolume) }}</div>
      </div>
      <div class="hero-card" style="padding: 16px">
        <div class="k">总时长 (分钟)</div>
        <div class="v" style="font-size: 22px">{{ overview.totalDurationMin ?? '-' }}</div>
      </div>
      <div class="hero-card" style="padding: 16px">
        <div class="k">总组数</div>
        <div class="v" style="font-size: 22px">{{ overview.totalSets ?? '-' }}</div>
      </div>
    </div>

    <div class="panel">
      <h3>训练容量趋势 (kg)</h3>
      <div ref="volumeEl" style="height: 300px"></div>
      <div v-if="!volume.length" class="empty"><span class="ic">◪</span>暂无数据</div>
    </div>

    <div class="panel">
      <h3>肌群分布（容量）</h3>
      <div ref="muscleEl" style="height: 300px"></div>
      <div v-if="!muscles.length" class="empty"><span class="ic">◪</span>暂无数据</div>
    </div>

    <div class="panel">
      <h3>个人最佳 (PR)</h3>
      <div v-if="!prs.length" class="empty"><span class="ic">★</span>还没有完成过训练</div>
      <div v-else class="table-wrap">
        <table class="table">
          <thead><tr><th>动作</th><th>最佳重量 (kg)</th><th>次数</th><th>日期</th></tr></thead>
          <tbody>
            <tr v-for="p in prs" :key="p.exerciseId">
              <td><b>{{ p.name }}</b></td>
              <td>{{ p.weightKg }}</td>
              <td>{{ p.reps }}</td>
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
import { getOverview, getVolume, getMuscleDistribution, getPr } from '../api/stats'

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
let volumeChart = null
let muscleChart = null

const fmtNum = (v) => (v == null ? '-' : Number(v).toFixed(0))

function renderVolume() {
  if (!volumeEl.value) return
  if (!volumeChart) volumeChart = echarts.init(volumeEl.value)
  volumeChart.setOption({
    tooltip: { trigger: 'axis' },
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
    tooltip: { trigger: 'item', formatter: '{b}: {c} kg ({d}%)' },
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
  await nextTick()
  renderVolume()
  renderMuscle()
}

function changeRange(v) {
  range.value = v
  load()
}

function onResize() {
  volumeChart?.resize()
  muscleChart?.resize()
}

onMounted(() => {
  load()
  window.addEventListener('resize', onResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  volumeChart?.dispose()
  muscleChart?.dispose()
})
</script>
