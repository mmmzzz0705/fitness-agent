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

    <p v-if="!groups.length" class="empty">
      <span class="ic">▤</span>
      还没有动作，点下方「添加动作」开始记录
    </p>

    <div v-for="g in groups" :key="g.exerciseId" class="set-card">
      <div class="ex">
        <b>{{ g.exerciseName }}</b>
        <span class="muted">{{ g.primaryMuscle }}</span>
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
import { ref, reactive, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { getWorkout, addSet, deleteSet, finishWorkout } from '../api/workout'
import ExercisePicker from '../components/ExercisePicker.vue'

const route = useRoute()
const session = ref({})
const sets = ref([])
const exercises = ref([])
const forms = reactive({})
const showPicker = ref(false)

const editing = computed(() => session.value.status === 'IN_PROGRESS')
const groups = computed(() =>
  exercises.value.map((ex) => ({
    ...ex,
    sets: sets.value.filter((s) => s.exerciseId === ex.exerciseId),
  }))
)

const fmtTime = (s) => (s ? s.replace('T', ' ').slice(5, 16) : '-')

function ensureForm(exId, lastSet) {
  if (forms[exId]) return
  forms[exId] = {
    weightKg: lastSet ? Number(lastSet.weightKg) : 0,
    reps: lastSet ? lastSet.reps : 8,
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

async function load() {
  const data = await getWorkout(route.params.id)
  session.value = data.session
  sets.value = data.sets
  for (const s of data.sets) {
    ensureExercise({ exerciseId: s.exerciseId, exerciseName: s.exerciseName, primaryMuscle: s.primaryMuscle })
    ensureForm(s.exerciseId, s)
  }
}

function pick(e) {
  ensureExercise({ exerciseId: e.id, exerciseName: e.name, primaryMuscle: e.primaryMuscle })
  ensureForm(e.id, null)
  showPicker.value = false
}

async function addOne(exId) {
  const f = forms[exId]
  if (!f.reps || f.reps < 1) {
    alert('请填写次数')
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
}

async function removeSet(setId) {
  await deleteSet(route.params.id, setId)
  await load()
}

async function finish() {
  if (!confirm('确定结束本次训练？')) return
  await finishWorkout(route.params.id)
  await load()
}

onMounted(load)
</script>
