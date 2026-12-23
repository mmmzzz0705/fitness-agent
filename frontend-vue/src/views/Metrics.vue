<template>
  <div>
    <PageHeader title="身体指标" subtitle="记录体重与体脂，观察变化趋势" :icon="Scale" tone="info" />

    <div class="panel">
      <div class="row between" style="margin-bottom: 12px">
        <h3><UserRound :size="17" />训练画像</h3>
        <span class="muted">AI 教练会读取这些信息（长期记忆）</span>
      </div>
      <div class="row" style="gap: 10px">
        <select class="input" v-model="profileForm.goal" style="width: 110px">
          <option value="">目标</option>
          <option v-for="g in ['增肌', '减脂', '力量', '耐力', '综合']" :key="g" :value="g">{{ g }}</option>
        </select>
        <select class="input" v-model="profileForm.experienceLevel" style="width: 120px">
          <option value="">训练水平</option>
          <option value="BEGINNER">新手</option>
          <option value="INTERMEDIATE">中级</option>
          <option value="ADVANCED">高级</option>
        </select>
        <input class="input" style="width: 110px" type="number" v-model.number="profileForm.weeklyFrequency" placeholder="每周次数" />
        <input class="input" style="width: 100px" type="number" step="0.1" v-model.number="profileForm.heightCm" placeholder="身高 cm" />
        <input class="input" style="width: 100px" type="number" step="0.1" v-model.number="profileForm.weightKg" placeholder="体重 kg" />
      </div>
      <div class="row" style="gap: 10px; margin-top: 10px">
        <input class="input grow" v-model="profileForm.equipment" placeholder="可用器械，如 哑铃、杠铃、健身房" />
        <input class="input grow" v-model="profileForm.injuries" placeholder="伤病/限制，如 左膝旧伤" />
        <input class="input grow" v-model="profileForm.preferences" placeholder="偏好，如 喜欢推拉腿分化" />
        <button class="btn" :disabled="savingProfile" @click="saveProfile">{{ savingProfile ? '保存中...' : '保存画像' }}</button>
      </div>
      <div class="row" style="gap: 10px; margin-top: 10px">
        <span class="muted">每日饮食目标</span>
        <input class="input" style="width: 120px" type="number" v-model.number="profileForm.dailyCalories" placeholder="热量 kcal" />
        <input class="input" style="width: 100px" type="number" v-model.number="profileForm.proteinG" placeholder="蛋白 g" />
        <input class="input" style="width: 100px" type="number" v-model.number="profileForm.carbsG" placeholder="碳水 g" />
        <input class="input" style="width: 100px" type="number" v-model.number="profileForm.fatG" placeholder="脂肪 g" />
      </div>
    </div>

    <div class="panel">
      <h3><Activity :size="17" />记录今日数据</h3>
      <div class="row">
        <input class="input" type="date" v-model="form.recordDate" />
        <input class="input" style="width: 120px" type="number" step="0.1" v-model.number="form.weightKg" placeholder="体重 kg" />
        <input class="input" style="width: 120px" type="number" step="0.1" v-model.number="form.bodyFatPct" placeholder="体脂率 %" />
        <button class="btn" :disabled="saving" @click="save">{{ saving ? '保存中...' : '保存' }}</button>
      </div>
    </div>

    <div class="panel">
      <h3><TrendingUp :size="17" />体重 / 体脂趋势</h3>
      <div ref="chartEl" style="height: 300px"></div>
      <div v-if="!list.length" class="empty"><span class="ic"><TrendingUp :size="34" :stroke-width="1.5" /></span>还没有数据</div>
    </div>

    <div class="panel">
      <h3><History :size="17" />历史记录</h3>
      <div v-if="!list.length" class="empty"><span class="ic"><History :size="34" :stroke-width="1.5" /></span>还没有数据</div>
      <div v-else class="table-wrap">
        <table class="table">
          <thead><tr><th>日期</th><th>体重 (kg)</th><th>体脂率 (%)</th></tr></thead>
          <tbody>
            <tr v-for="m in [...list].reverse()" :key="m.id">
              <td>{{ m.recordDate }}</td>
              <td>{{ m.weightKg ?? '-' }}</td>
              <td>{{ m.bodyFatPct ?? '-' }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onBeforeUnmount, nextTick } from 'vue'
import * as echarts from 'echarts'
import { listMetrics, saveMetric } from '../api/metric'
import { getProfile, updateProfile } from '../api/profile'
import { toast } from '../utils/toast'
import PageHeader from '../components/PageHeader.vue'
import { Scale, UserRound, Activity, TrendingUp, History } from 'lucide-vue-next'

const profileForm = reactive({
  goal: '', experienceLevel: '', weeklyFrequency: null, heightCm: null, weightKg: null,
  equipment: '', injuries: '', preferences: '',
  dailyCalories: null, proteinG: null, carbsG: null, fatG: null,
})
const savingProfile = ref(false)

async function loadProfile() {
  const p = await getProfile()
  Object.assign(profileForm, {
    goal: p.goal || '',
    experienceLevel: p.experienceLevel || '',
    weeklyFrequency: p.weeklyFrequency ?? null,
    heightCm: p.heightCm ?? null,
    weightKg: p.weightKg ?? null,
    equipment: p.equipment || '',
    injuries: p.injuries || '',
    preferences: p.preferences || '',
    dailyCalories: p.dailyCalories ?? null,
    proteinG: p.proteinG ?? null,
    carbsG: p.carbsG ?? null,
    fatG: p.fatG ?? null,
  })
}

async function saveProfile() {
  savingProfile.value = true
  try {
    await updateProfile({
      goal: profileForm.goal || null,
      experienceLevel: profileForm.experienceLevel || null,
      weeklyFrequency: profileForm.weeklyFrequency || null,
      heightCm: profileForm.heightCm || null,
      weightKg: profileForm.weightKg || null,
      equipment: profileForm.equipment || null,
      injuries: profileForm.injuries || null,
      preferences: profileForm.preferences || null,
      dailyCalories: profileForm.dailyCalories || null,
      proteinG: profileForm.proteinG || null,
      carbsG: profileForm.carbsG || null,
      fatG: profileForm.fatG || null,
    })
    toast('画像已保存', 'success')
  } finally {
    savingProfile.value = false
  }
}

const todayStr = () => {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

const list = ref([])
const chartEl = ref(null)
const saving = ref(false)
const form = reactive({ recordDate: todayStr(), weightKg: null, bodyFatPct: null })
let chart = null

function render() {
  if (!chartEl.value) return
  if (!chart) chart = echarts.init(chartEl.value)
  chart.setOption({
    tooltip: { trigger: 'axis', renderMode: 'richText' },
    legend: { data: ['体重 (kg)', '体脂率 (%)'], top: 0 },
    grid: { left: 44, right: 44, top: 36, bottom: 28 },
    xAxis: { type: 'category', data: list.value.map((m) => m.recordDate), axisLine: { lineStyle: { color: '#EAECF0' } }, axisLabel: { color: '#98A2B3' } },
    yAxis: [
      { type: 'value', name: 'kg', scale: true, axisLabel: { color: '#98A2B3' }, splitLine: { lineStyle: { color: '#F2F4F7' } } },
      { type: 'value', name: '%', scale: true, axisLabel: { color: '#98A2B3' }, splitLine: { show: false } },
    ],
    series: [
      { name: '体重 (kg)', type: 'line', smooth: true, symbolSize: 6, data: list.value.map((m) => m.weightKg), itemStyle: { color: '#FF5A1F' }, areaStyle: { color: 'rgba(255,90,31,.08)' } },
      { name: '体脂率 (%)', type: 'line', smooth: true, symbolSize: 6, yAxisIndex: 1, data: list.value.map((m) => m.bodyFatPct), itemStyle: { color: '#2E90FA' } },
    ],
  })
}

async function load() {
  list.value = await listMetrics()
  await nextTick()
  render()
}

async function save() {
  if (form.weightKg == null && form.bodyFatPct == null) {
    toast('体重和体脂至少填一个', 'error')
    return
  }
  saving.value = true
  try {
    await saveMetric({ ...form })
    form.weightKg = null
    form.bodyFatPct = null
    await load()
  } finally {
    saving.value = false
  }
}

function onResize() {
  chart?.resize()
}

onMounted(() => {
  load()
  loadProfile()
  window.addEventListener('resize', onResize)
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  chart?.dispose()
})
</script>
