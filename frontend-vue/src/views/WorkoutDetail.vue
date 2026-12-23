<template>
  <div>
    <div class="panel" style="padding: 16px 20px">
      <div class="row between">
        <div>
          <h3 style="margin: 0">
            {{ session.name }}
            <span class="tag" :class="editing ? '' : 'g'">{{ editing ? '进行中' : '已完成' }}</span>
          </h3>
          <div class="muted" style="margin-top: 4px">
            开始 {{ fmtTime(session.startedAt) }} · {{ session.durationMin ?? '-' }} 分钟 · 容量 {{ session.totalVolume ?? '-' }} kg
          </div>
        </div>
        <router-link to="/workouts" class="btn ghost sm"><ArrowLeft :size="14" />返回列表</router-link>
      </div>
    </div>

    <div v-if="planDay" class="panel" style="padding: 14px 18px">
      <div class="row between">
        <b style="font-size: 14px">今日计划 · {{ planDay.title || '训练' }}</b>
        <span class="muted">已按计划预填重量/次数，直接记录每组即可</span>
      </div>
      <div class="row" style="margin-top: 10px; gap: 8px">
        <span v-for="t in planDay.exercises" :key="t.exerciseId" class="tag" :class="doneCount(t.exerciseId) >= t.targetSets ? 'g' : 'gray'">
          {{ t.exerciseName }} {{ t.targetSets }}×{{ t.targetReps || '-' }}
          <template v-if="doneCount(t.exerciseId) >= t.targetSets"> ✓</template>
          <template v-else> ({{ doneCount(t.exerciseId) }}/{{ t.targetSets }})</template>
        </span>
      </div>
    </div>

    <p v-if="!groups.length" class="empty">
      <span class="ic"><Dumbbell :size="34" :stroke-width="1.5" /></span>
      还没有动作，点下方「添加动作」开始记录
    </p>

    <div v-for="g in groups" :key="g.exerciseId" class="set-card">
      <div class="ex">
        <div style="min-width: 0">
          <b>{{ g.exerciseName }}</b>
          <span class="muted">{{ g.primaryMuscle }}<template v-if="planTargetOf(g.exerciseId)"> · 计划 {{ planTargetOf(g.exerciseId).targetSets }}×{{ planTargetOf(g.exerciseId).targetReps || '-' }}</template></span>
        </div>
        <button v-if="editing" class="btn sm ghost replace-btn" @click="openReplace(g)"><RefreshCw :size="13" />更换动作</button>
      </div>
      <div v-if="lastMap[g.exerciseId]" class="muted" style="font-size: 12px; margin: 2px 0 4px">
        上次（{{ lastMap[g.exerciseId].date }}）：{{ lastMap[g.exerciseId].sets.map((s) => s.weightKg + 'kg×' + s.reps).join('，') }}
      </div>

      <div v-for="s in g.sets" :key="s.id" class="srow">
        <span class="idx" :class="{ on: s.isWarmup }">{{ s.isWarmup ? '热' : s.setIndex }}</span>
        <span class="w">{{ s.weightKg }} kg × {{ s.reps }}</span>
        <span class="rpe" v-if="s.rpe">RPE {{ s.rpe }}</span>
        <span class="ok">✓</span>
        <button v-if="editing" class="btn sm danger" @click="removeSet(s.id)">删</button>
      </div>

      <template v-if="editing">
        <div class="srow edit">
          <span class="idx on">{{ nextIndex(g) }}</span>
          <span class="step">
            <button @click="dec(forms[g.exerciseId], 'weightKg', 2.5)">−</button>
            <b><em>kg</em>{{ forms[g.exerciseId].weightKg ?? 0 }}</b>
            <button @click="inc(forms[g.exerciseId], 'weightKg', 2.5)">＋</button>
          </span>
          <span class="step">
            <button @click="dec(forms[g.exerciseId], 'reps', 1)">−</button>
            <b>{{ forms[g.exerciseId].reps ?? 0 }}</b>
            <button @click="inc(forms[g.exerciseId], 'reps', 1)">＋</button>
          </span>
        </div>
        <div class="row" style="margin-top: 8px; gap: 8px">
          <input class="input sm" style="width: 84px" type="number" step="0.5" v-model.number="forms[g.exerciseId].rpe" placeholder="RPE" />
          <label class="muted" style="display: flex; align-items: center; gap: 4px">
            <input type="checkbox" v-model="forms[g.exerciseId].isWarmup" /> 热身组
          </label>
          <button class="btn" style="flex: 1; min-width: 130px; height: 38px" @click="addOne(g.exerciseId)">
            <Plus :size="15" :stroke-width="2.4" />记录第 {{ nextIndex(g) }} 组
          </button>
        </div>
      </template>
    </div>

    <template v-if="editing">
      <div v-if="restLeft > 0" class="rest-bar">
        <div class="row between">
          <b style="display: inline-flex; align-items: center; gap: 6px"><Timer :size="17" />组间休息 {{ fmtRest(restLeft) }}</b>
          <div class="row" style="gap: 6px">
            <span v-for="sec in REST_OPTIONS" :key="sec" class="chip" :class="{ on: restTotal === sec }" @click="startRest(sec)">{{ sec }}s</span>
            <button class="btn sm ghost" @click="stopRest">跳过</button>
          </div>
        </div>
        <div class="rest-progress"><i :style="{ width: (restLeft / restTotal) * 100 + '%' }"></i></div>
      </div>

      <button class="add-row" @click="showPicker = true"><Plus :size="17" />添加动作</button>
      <div class="action-bar">
        <button class="btn ghost" @click="showPicker = true"><Plus :size="15" />动作</button>
        <button class="btn" @click="finish"><CheckCircle2 :size="15" />结束训练</button>
      </div>
    </template>
    <div v-else class="empty" style="padding-top: 16px">
      <span class="ic"><CheckCircle2 :size="34" :stroke-width="1.5" /></span>
      本次训练已结束，下次继续加油
    </div>

    <!-- 更换动作：按当前动作推荐同肌群/同器械动作，也可进入完整动作库 -->
    <div v-if="replaceTarget" class="modal-mask" @click.self="closeReplace">
      <div class="modal" style="width: 640px; max-height: 84vh; overflow-y: auto">
        <div class="row between" style="margin-bottom: 6px">
          <b style="font-size: 16px; display: inline-flex; align-items: center; gap: 7px"><RefreshCw :size="17" />更换动作</b>
          <button class="btn sm ghost icon-only" @click="closeReplace"><X :size="15" /></button>
        </div>
        <div class="muted" style="font-size: 13px; margin-bottom: 10px">
          当前：{{ replaceTarget.name }}
          <template v-if="replaceTarget.muscle"> · {{ replaceTarget.muscle }}</template>
          <template v-if="replaceTarget.equipment"> · {{ replaceTarget.equipment }}</template>
          <template v-if="replaceSetCount">（已记录 {{ replaceSetCount }} 组，更换后原记录保留）</template>
        </div>
        <div class="chips" style="margin-bottom: 10px">
          <span
            v-for="grp in EQUIPMENT_GROUPS"
            :key="grp.key"
            class="chip"
            :class="{ on: altGroup === grp.key }"
            @click="altGroup = grp.key"
          >{{ grp.label }}</span>
        </div>
        <div v-if="altLoading" class="muted" style="padding: 20px 0">正在为你推荐可替换的动作…</div>
        <div v-else-if="!filteredAlternatives.length" class="empty">这个器械分类下暂无推荐，试试「进入动作库更换」</div>
        <div v-else class="alt-list">
          <div v-for="e in filteredAlternatives" :key="e.id" class="alt-item" @click="applyReplace(e, replaceTarget.exerciseId)">
            <img v-if="e.imageUrl" :src="e.imageUrl" @error="e.imageUrl = ''" />
            <div v-else class="ph"></div>
            <div class="alt-info">
              <div class="alt-name">{{ e.name }}</div>
              <div class="muted" style="font-size: 12px">{{ e.bodyPart }} · {{ e.subMuscle }} · {{ e.equipment }}</div>
            </div>
            <span class="tag b">{{ e.match }}</span>
            <span class="btn sm" style="pointer-events: none">更换</span>
          </div>
        </div>
        <div class="row between" style="margin-top: 14px; gap: 10px">
          <span class="muted" style="font-size: 12px">推荐优先同肌群、同器械；也可以去完整动作库自选</span>
          <button class="btn ghost" @click="openLibraryReplace">进入动作库更换</button>
        </div>
      </div>
    </div>

    <ExercisePicker v-if="showPicker" @pick="pick" @close="closePicker" />
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import { getWorkout, addSet, deleteSet, finishWorkout, getLastSets } from '../api/workout'
import { getExercise, getAlternatives } from '../api/exercise'
import ExercisePicker from '../components/ExercisePicker.vue'
import { EQUIPMENT_GROUPS, inEquipmentGroup } from '../constants'
import { toast } from '../utils/toast'
import {
  ArrowLeft, Dumbbell, RefreshCw, Plus, Timer, CheckCircle2, X,
} from 'lucide-vue-next'

const REST_OPTIONS = [60, 90, 120, 180]

const route = useRoute()
const session = ref({})
const sets = ref([])
const exercises = ref([])
const forms = reactive({})
const showPicker = ref(false)
const lastMap = ref({})
const planDay = ref(null)
const restLeft = ref(0)
const restTotal = ref(90)
let restTimer = null

// 更换动作
const replaceTarget = ref(null)
const alternatives = ref([])
const altLoading = ref(false)
const altGroup = ref('')
const replaceOldId = ref(null)
// 本次训练内已替换的「计划动作」映射：oldId -> new item，防止重新加载后旧计划动作重新出现
const replacedMap = ref({})
const filteredAlternatives = computed(() =>
  alternatives.value.filter((e) => inEquipmentGroup(e.equipment, altGroup.value))
)
const replaceSetCount = computed(() =>
  replaceTarget.value ? sets.value.filter((s) => s.exerciseId === replaceTarget.value.exerciseId).length : 0
)

const editing = computed(() => session.value.status === 'IN_PROGRESS')
const groups = computed(() =>
  exercises.value.map((ex) => ({
    ...ex,
    sets: sets.value.filter((s) => s.exerciseId === ex.exerciseId),
  }))
)

const fmtTime = (s) => (s ? s.replace('T', ' ').slice(5, 16) : '-')
const fmtRest = (sec) => `${String(Math.floor(sec / 60)).padStart(2, '0')}:${String(sec % 60).padStart(2, '0')}`

function parseReps(reps) {
  const n = parseInt(String(reps || '').replace(/[^0-9]/g, ''), 10)
  return Number.isFinite(n) && n > 0 ? n : 8
}

function planTargetOf(exId) {
  return planDay.value?.exercises?.find((t) => t.exerciseId === exId) || null
}

function doneCount(exId) {
  return sets.value.filter((s) => s.exerciseId === exId && !s.isWarmup).length
}

function ensureForm(exId, lastSet, target) {
  if (forms[exId]) return
  forms[exId] = {
    weightKg: lastSet ? Number(lastSet.weightKg) : (target?.targetWeight ? Number(target.targetWeight) : 0),
    reps: lastSet ? lastSet.reps : parseReps(target?.targetReps),
    rpe: null,
    isWarmup: false,
  }
}

function ensureExercise(e) {
  if (!exercises.value.find((x) => x.exerciseId === e.exerciseId)) {
    exercises.value.push(e)
  }
}

function nextIndex(g) {
  const max = g.sets
    .filter((s) => !s.isWarmup)
    .reduce((m, s) => Math.max(m, s.setIndex || 0), 0)
  return max + 1
}

function inc(f, key, step) {
  f[key] = Math.round(((f[key] ?? 0) + step) * 10) / 10
}

function dec(f, key, step) {
  const min = key === 'reps' ? 1 : 0
  f[key] = Math.max(min, Math.round(((f[key] ?? 0) - step) * 10) / 10)
}

async function loadLastSets() {
  const ids = exercises.value.map((e) => e.exerciseId)
  if (!ids.length) {
    lastMap.value = {}
    return
  }
  const rows = await getLastSets(ids)
  const map = {}
  for (const r of rows) {
    if (!map[r.exerciseId]) map[r.exerciseId] = { date: r.date, sets: [] }
    map[r.exerciseId].sets.push({ weightKg: r.weightKg, reps: r.reps })
  }
  lastMap.value = map
}

async function load() {
  const data = await getWorkout(route.params.id)
  session.value = data.session
  sets.value = data.sets
  planDay.value = data.planDay || null

  if (planDay.value?.exercises) {
    for (const t of planDay.value.exercises) {
      ensureExercise({ exerciseId: t.exerciseId, exerciseName: t.exerciseName, primaryMuscle: t.primaryMuscle })
      ensureForm(t.exerciseId, null, t)
    }
  }
  for (const s of data.sets) {
    ensureExercise({ exerciseId: s.exerciseId, exerciseName: s.exerciseName, primaryMuscle: s.primaryMuscle })
    ensureForm(s.exerciseId, s, planTargetOf(s.exerciseId))
  }
  applyLocalReplacements()
  await loadLastSets()
}

function applyLocalReplacements() {
  for (const [oldKey, item] of Object.entries(replacedMap.value)) {
    const oldId = Number(oldKey)
    const pt = planDay.value?.exercises?.find((t) => t.exerciseId === oldId)
    if (pt) {
      pt.exerciseId = item.exerciseId
      pt.exerciseName = item.exerciseName
      pt.primaryMuscle = item.primaryMuscle
    }
    if (sets.value.some((s) => s.exerciseId === oldId)) {
      delete replacedMap.value[oldKey]
      continue
    }
    const idx = exercises.value.findIndex((x) => x.exerciseId === oldId)
    if (idx >= 0) {
      if (exercises.value.some((x) => x.exerciseId === item.exerciseId)) exercises.value.splice(idx, 1)
      else exercises.value.splice(idx, 1, item)
    } else if (!exercises.value.some((x) => x.exerciseId === item.exerciseId)) {
      ensureExercise(item)
    }
    delete forms[oldId]
    ensureForm(item.exerciseId, null, planTargetOf(item.exerciseId))
  }
}

async function openReplace(g) {
  const oldId = g.exerciseId
  replaceTarget.value = {
    exerciseId: oldId,
    name: g.exerciseName,
    muscle: g.primaryMuscle || '',
    equipment: '',
  }
  alternatives.value = []
  altGroup.value = ''
  replaceOldId.value = null
  altLoading.value = true
  try {
    const [detail, alts] = await Promise.all([
      getExercise(oldId).catch(() => null),
      getAlternatives(oldId, 20).catch(() => []),
    ])
    if (detail) {
      replaceTarget.value = {
        exerciseId: oldId,
        name: detail.name,
        muscle: [detail.bodyPart, detail.subMuscle].filter(Boolean).join(' · ') || detail.primaryMuscle || '',
        equipment: detail.equipment || '',
      }
    }
    alternatives.value = alts || []
  } finally {
    altLoading.value = false
  }
}

function closeReplace() {
  replaceTarget.value = null
  replaceOldId.value = null
}

function openLibraryReplace() {
  replaceOldId.value = replaceTarget.value.exerciseId
  replaceTarget.value = null
  showPicker.value = true
}

function applyReplace(e, oldId) {
  if (!oldId) return
  const old = exercises.value.find((x) => x.exerciseId === oldId)
  const oldName = old?.exerciseName || replaceTarget.value?.name || '原动作'
  const doneSets = sets.value.filter((s) => s.exerciseId === oldId).length
  const item = { exerciseId: e.id, exerciseName: e.name, primaryMuscle: e.primaryMuscle || e.subMuscle }
  if (doneSets === 0) {
    const idx = exercises.value.findIndex((x) => x.exerciseId === oldId)
    if (idx >= 0) exercises.value.splice(idx, 1, item)
    else ensureExercise(item)
    delete forms[oldId]
    replacedMap.value[oldId] = item
    // 无已记录组：同步今日计划里的目标动作（仅本次训练会话内）
    const pt = planDay.value?.exercises?.find((t) => t.exerciseId === oldId)
    if (pt) {
      pt.exerciseId = e.id
      pt.exerciseName = e.name
      pt.primaryMuscle = e.primaryMuscle || e.subMuscle
    }
  } else {
    // 已有组记录保留在原动作下，新动作作为追加组
    ensureExercise(item)
  }
  ensureForm(e.id, null, planTargetOf(e.id))
  replaceTarget.value = null
  replaceOldId.value = null
  loadLastSets()
  toast(
    doneSets === 0
      ? `已更换为「${e.name}」`
      : `「${oldName}」已记录 ${doneSets} 组，已保留；已添加「${e.name}」`,
    'success'
  )
}

function closePicker() {
  showPicker.value = false
  replaceOldId.value = null
}

function pick(e) {
  if (replaceOldId.value) {
    const oldId = replaceOldId.value
    showPicker.value = false
    applyReplace(e, oldId)
    return
  }
  ensureExercise({ exerciseId: e.id, exerciseName: e.name, primaryMuscle: e.primaryMuscle })
  ensureForm(e.id, null, planTargetOf(e.id))
  showPicker.value = false
}

function startRest(sec) {
  stopRest()
  restTotal.value = sec
  restLeft.value = sec
  restTimer = setInterval(() => {
    restLeft.value -= 1
    if (restLeft.value <= 0) {
      stopRest()
      toast('休息结束，开始下一组', 'success')
    }
  }, 1000)
}

function stopRest() {
  if (restTimer) {
    clearInterval(restTimer)
    restTimer = null
  }
  restLeft.value = 0
}

async function addOne(exId) {
  const f = forms[exId]
  if (!f.reps || f.reps < 1) {
    toast('请填写次数', 'error')
    return
  }
  await addSet(route.params.id, {
    exerciseId: exId,
    weightKg: f.weightKg ?? 0,
    reps: f.reps,
    rpe: f.rpe || null,
    isWarmup: f.isWarmup ? 1 : 0,
  })
  await load()
  if (!f.isWarmup) startRest(restTotal.value || 90)
}

async function removeSet(setId) {
  await deleteSet(route.params.id, setId)
  await load()
}

async function finish() {
  if (!confirm('确定结束本次训练？')) return
  await finishWorkout(route.params.id)
  stopRest()
  await load()
  toast('训练已结束，容量已统计', 'success')
}

onMounted(load)
onBeforeUnmount(stopRest)
</script>

<style scoped>
.replace-btn { flex-shrink: 0; white-space: nowrap; }
.alt-list { display: flex; flex-direction: column; gap: 4px; }
.alt-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px;
  border-radius: 12px;
  cursor: pointer;
}
.alt-item:hover { background: var(--primary-soft); }
.alt-item img,
.alt-item .ph {
  width: 56px;
  height: 44px;
  object-fit: cover;
  border-radius: 8px;
  background: var(--surface-2);
  flex-shrink: 0;
}
.alt-info { flex: 1; min-width: 0; }
.alt-name { font-weight: 600; font-size: 14px; }
</style>
