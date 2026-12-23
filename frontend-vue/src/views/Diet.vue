<template>
  <div>
    <PageHeader title="饮食记录" subtitle="记录每一餐，控制热量与宏量营养素" :icon="UtensilsCrossed" tone="success">
      <input class="input" type="date" v-model="date" @change="load" />
    </PageHeader>

    <div class="panel">
      <div class="ring-wrap">
        <div class="ring" :style="{ '--p': kcalPct }">
          <div class="inner">
            <div>
              <b>{{ fmt(summary.calories) }}</b>
              <span>/ {{ targets.calories }} kcal</span>
            </div>
          </div>
        </div>
        <div class="macro">
          <div class="m-row">
            <span style="width: 36px">蛋白</span>
            <span class="bar"><i :style="{ width: pctOf(summary.proteinG, targets.proteinG) + '%', background: 'var(--success)' }"></i></span>
            <b>{{ fmt(summary.proteinG) }} / {{ targets.proteinG }} g</b>
          </div>
          <div class="m-row">
            <span style="width: 36px">碳水</span>
            <span class="bar"><i :style="{ width: pctOf(summary.carbsG, targets.carbsG) + '%', background: 'var(--warn)' }"></i></span>
            <b>{{ fmt(summary.carbsG) }} / {{ targets.carbsG }} g</b>
          </div>
          <div class="m-row">
            <span style="width: 36px">脂肪</span>
            <span class="bar"><i :style="{ width: pctOf(summary.fatG, targets.fatG) + '%', background: 'var(--info)' }"></i></span>
            <b>{{ fmt(summary.fatG) }} / {{ targets.fatG }} g</b>
          </div>
        </div>
      </div>
    </div>

    <div v-for="m in MEALS" :key="m.key" class="panel" style="padding: 16px 18px">
      <div class="row between" style="margin-bottom: 6px">
        <div class="row" style="gap: 8px">
          <b style="font-size: 15px">{{ m.label }}</b>
          <span class="muted">{{ fmt(mealKcal(m.key)) }} kcal</span>
        </div>
        <button class="btn sm ghost" @click="openFoodModal(m.key)"><Plus :size="14" />添加食物</button>
      </div>

      <div v-if="records(m.key).length">
        <div v-for="r in records(m.key)" :key="r.id" class="srow" style="padding: 10px 0">
          <span class="w">{{ r.foodName }} <span class="muted" style="font-weight: 400">× {{ r.amount }}</span></span>
          <span class="muted" style="font-size: 12px">蛋 {{ r.proteinG }} · 碳 {{ r.carbsG }} · 脂 {{ r.fatG }}</span>
          <b style="min-width: 72px; text-align: right">{{ r.calories }} kcal</b>
          <button class="btn sm danger" @click="removeRecord(r.id)">删</button>
        </div>
      </div>
      <div v-else class="muted" style="padding: 8px 0 2px">还没有记录</div>
    </div>

    <!-- 食物选择 -->
    <div v-if="foodModal" class="modal-mask" @click.self="foodModal = null">
      <div class="modal" style="width: 680px">
        <div class="row between" style="margin-bottom: 12px">
          <b style="font-size: 16px">添加食物到「{{ mealLabel(foodModal) }}」</b>
          <button class="btn sm ghost" @click="foodModal = null">关闭</button>
        </div>
        <div class="row" style="margin-bottom: 10px">
          <input class="input grow" v-model="foodKw" placeholder="搜索食物（如 鸡胸肉）" @keyup.enter="searchFoods" />
          <button class="btn sm" @click="searchFoods">搜索</button>
        </div>

        <div class="table-wrap">
          <table class="table">
            <thead><tr><th>食物</th><th>单位</th><th>热量</th><th>蛋白/碳水/脂肪</th><th style="width: 140px">份数</th></tr></thead>
            <tbody>
              <tr v-for="f in foods" :key="f.id">
                <td><b>{{ f.name }}</b></td>
                <td class="muted">{{ f.servingUnit }}</td>
                <td>{{ f.calories }} kcal</td>
                <td class="muted">{{ f.proteinG }} / {{ f.carbsG }} / {{ f.fatG }} g</td>
                <td>
                  <div class="row" style="gap: 6px; flex-wrap: nowrap">
                    <input class="input sm" style="width: 64px" type="number" step="0.5" min="0.5" v-model.number="amounts[f.id]" />
                    <button class="btn sm" @click="addFood(f)">添加</button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <details style="margin-top: 14px">
          <summary class="muted" style="cursor: pointer">找不到？自定义食物（每 100g）</summary>
          <div class="row" style="margin-top: 10px">
            <input class="input sm" style="width: 110px" v-model="custom.name" placeholder="名称" />
            <input class="input sm" style="width: 84px" type="number" v-model.number="custom.calories" placeholder="热量 kcal" />
            <input class="input sm" style="width: 72px" type="number" v-model.number="custom.proteinG" placeholder="蛋白 g" />
            <input class="input sm" style="width: 72px" type="number" v-model.number="custom.carbsG" placeholder="碳水 g" />
            <input class="input sm" style="width: 72px" type="number" v-model.number="custom.fatG" placeholder="脂肪 g" />
            <button class="btn sm" @click="addCustomFood">创建并添加</button>
          </div>
        </details>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { listFoods, createFood, getDietSummary, addDiet, deleteDiet } from '../api/diet'
import { getProfile } from '../api/profile'
import { toast } from '../utils/toast'
import PageHeader from '../components/PageHeader.vue'
import { UtensilsCrossed, Plus } from 'lucide-vue-next'

const MEALS = [
  { key: 'BREAKFAST', label: '早餐' },
  { key: 'LUNCH', label: '午餐' },
  { key: 'DINNER', label: '晚餐' },
  { key: 'SNACK', label: '加餐' },
]
const targets = reactive({ calories: 2200, proteinG: 150, carbsG: 250, fatG: 65 })
const mealLabel = (k) => MEALS.find((m) => m.key === k)?.label || k

const todayStr = () => {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

const date = ref(todayStr())
const summary = ref({ meals: {} })
const foodModal = ref(null)
const foods = ref([])
const foodKw = ref('')
const amounts = reactive({})
const custom = reactive({ name: '', calories: null, proteinG: null, carbsG: null, fatG: null })

const fmt = (v) => (v == null ? 0 : Number(v).toFixed(1).replace(/\.0$/, ''))
const records = (meal) => summary.value.meals?.[meal] || []
const mealKcal = (meal) => records(meal).reduce((s, r) => s + Number(r.calories || 0), 0)
const kcalPct = computed(() => Math.min(100, Math.round((Number(summary.value.calories || 0) / targets.calories) * 100)))
const pctOf = (v, target) => Math.min(100, Math.round((Number(v || 0) / target) * 100))

async function load() {
  summary.value = await getDietSummary(date.value)
}

async function searchFoods() {
  const data = await listFoods({ keyword: foodKw.value || undefined, size: 50 })
  foods.value = data.list
  for (const f of foods.value) {
    if (amounts[f.id] == null) amounts[f.id] = 1
  }
}

function openFoodModal(meal) {
  foodModal.value = meal
  searchFoods()
}

async function addFood(f) {
  await addDiet({
    recordDate: date.value,
    mealType: foodModal.value,
    foodId: f.id,
    amount: amounts[f.id] || 1,
  })
  await load()
}

async function addCustomFood() {
  if (!custom.name.trim() || !custom.calories) {
    toast('请填写名称和热量', 'error')
    return
  }
  const f = await createFood({
    name: custom.name,
    calories: custom.calories,
    proteinG: custom.proteinG || 0,
    carbsG: custom.carbsG || 0,
    fatG: custom.fatG || 0,
  })
  await addDiet({ recordDate: date.value, mealType: foodModal.value, foodId: f.id, amount: 1 })
  Object.assign(custom, { name: '', calories: null, proteinG: null, carbsG: null, fatG: null })
  await Promise.all([load(), searchFoods()])
}

async function removeRecord(id) {
  await deleteDiet(id)
  await load()
}

async function loadTargets() {
  try {
    const p = await getProfile()
    if (p.dailyCalories) targets.calories = p.dailyCalories
    if (p.proteinG) targets.proteinG = p.proteinG
    if (p.carbsG) targets.carbsG = p.carbsG
    if (p.fatG) targets.fatG = p.fatG
  } catch (e) {
    // 未登录或无画像时用默认值
  }
}

onMounted(() => {
  load()
  loadTargets()
})
</script>
