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
        <router-link to="/workouts" class="btn ghost sm">返回列表</router-link>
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
      <span class="ic">▤</span>
      还没有动作，点下方「添加动作」开始记录
    </p>

    <div v-for="g in groups" :key="g.exerciseId" class="set-card">
      <div class="ex">
        <b>{{ g.exerciseName }}</b>
        <span class="muted">{{ g.primaryMuscle }}<template v-if="planTargetOf(g.exerciseId)"> · 计划 {{ planTargetOf(g.exerciseId).targetSets }}×{{ planTargetOf(g.exerciseId).targetReps || '-' }}</template></span>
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
            ＋ 记录第 {{ nextIndex(g) }} 组
          </button>
        </div>
      </template>
    </div>

    <template v-if="editing">
      <div v-if="restLeft > 0" class="rest-bar">
        <div class="row between">
          <b>组间休息 {{ fmtRest(restLeft) }}</b>
          <div class="row" style="gap: 6px">
            <span v-for="sec in REST_OPTIONS" :key="sec" class="chip" :class="{ on: restTotal === sec }" @click="startRest(sec)">{{ sec }}s</span>
            <button class="btn sm ghost" @click="stopRest">跳过</button>
          </div>
        </div>
        <div class="rest-progress"><i :style="{ width: (restLeft / restTotal) * 100 + '%' }"></i></div>
      </div>

      <button class="add-row" @click="showPicker = true">＋ 添加动作</button>
      <div class="action-bar">
        <button class="btn ghost" @click="showPicker = true">＋ 动作</button>
        <button class="btn" @click="finish">结束训练</button>
      </div>
    </template>
    <div v-else class="empty" style="padding-top: 16px">
      <span class="ic">✓</span>
      本次训练已结束，下次继续加油
    </div>

    <ExercisePicker v-if="showPicker" @pick="pick" @close="showPicker = false" />
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import { getWorkout, addSet, deleteSet, finishWorkout, getLastSets } from '../api/workout'
import ExercisePicker from '../components/ExercisePicker.vue'
import { toast } from '../utils/toast'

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
  await loadLastSets()
}

function pick(e) {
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
