<template>
  <div>
    <PageHeader title="训练计划" subtitle="安排周期化训练，支持 AI 生成与手动编排" :icon="ClipboardList" tone="violet">
      <button class="btn" @click="openCreate"><Plus :size="15" :stroke-width="2.4" />新建计划</button>
    </PageHeader>

    <div class="panel" style="padding: 8px 18px">
      <div v-if="!plans.length" class="empty"><span class="ic"><ClipboardList :size="34" :stroke-width="1.5" /></span>还没有训练计划，点右上角「新建计划」或让 AI 教练帮你生成</div>
      <div v-else class="list">
        <div v-for="p in plans" :key="p.id" class="li" style="cursor: default">
          <span class="dot"><ClipboardList :size="17" :stroke-width="2" /></span>
          <div class="m">
            <b>{{ p.name }}</b>
            <span>{{ p.goal || '未设目标' }} · {{ p.weeks ? p.weeks + ' 周' : '不限周期' }}</span>
          </div>
          <span class="tag" :class="p.status === 'ACTIVE' ? 'g' : 'gray'">{{ statusLabel(p.status) }}</span>
          <div class="row" style="gap: 6px; flex-wrap: nowrap">
            <button class="btn sm ghost" @click="view(p.id)">查看</button>
            <button class="btn sm ghost" v-if="p.status !== 'ACTIVE'" @click="activate(p.id)">激活</button>
            <button class="btn sm ghost" @click="openEdit(p.id)">编辑</button>
            <button class="btn sm danger" @click="remove(p.id)">删</button>
          </div>
        </div>
      </div>
    </div>

    <!-- 查看详情 -->
    <div v-if="detail" class="modal-mask" @click.self="detail = null">
      <div class="modal" style="width: 720px">
        <div class="row between">
          <b style="font-size: 16px">{{ detail.plan.name }} <span class="tag" :class="detail.plan.status === 'ACTIVE' ? 'g' : 'gray'">{{ statusLabel(detail.plan.status) }}</span></b>
          <button class="btn sm ghost" @click="detail = null">关闭</button>
        </div>
        <div class="muted" style="margin: 8px 0 16px">
          目标：{{ detail.plan.goal || '-' }} · 周期：{{ detail.plan.weeks || '-' }} 周
          <span v-if="detail.plan.description"> · {{ detail.plan.description }}</span>
        </div>
        <div v-for="d in detail.days" :key="d.id" style="margin-bottom: 16px">
          <div class="row between" style="margin-bottom: 6px">
            <div class="group-title" style="margin: 0">第 {{ d.dayIndex }} 天 · {{ d.title || '训练' }} <span v-if="d.isRest" class="tag gray">休息日</span></div>
            <button v-if="!d.isRest && d.exercises.length" class="btn sm" @click="startFromDay(d)"><Play :size="13" fill="currentColor" :stroke-width="1.5" />按这天开练</button>
          </div>
          <div v-if="d.exercises.length" class="table-wrap">
            <table class="table">
              <thead><tr><th>动作</th><th>组数</th><th>次数</th><th>肌群</th></tr></thead>
              <tbody>
                <tr v-for="e in d.exercises" :key="e.id">
                  <td>{{ e.exerciseName }}</td>
                  <td>{{ e.targetSets }}</td>
                  <td>{{ e.targetReps || '-' }}</td>
                  <td>{{ e.primaryMuscle || '-' }}</td>
                </tr>
              </tbody>
            </table>
          </div>
          <p v-else class="muted" style="margin: 4px 0">无动作</p>
        </div>
      </div>
    </div>

    <!-- 编辑/新建 -->
    <div v-if="editor" class="modal-mask" @click.self="editor = null">
      <div class="modal" style="width: 760px">
        <div class="row between" style="margin-bottom: 14px">
          <b style="font-size: 16px">{{ editor.id ? '编辑计划' : '新建计划' }}</b>
          <div class="row">
            <button class="btn sm" :disabled="saving" @click="save">{{ saving ? '保存中...' : '保存' }}</button>
            <button class="btn sm ghost" @click="editor = null">取消</button>
          </div>
        </div>
        <div class="row" style="margin-bottom: 14px">
          <input class="input grow" v-model="editor.name" placeholder="计划名称，如 推拉腿 4 周计划" />
          <select class="input" v-model="editor.goal">
            <option v-for="g in GOALS" :key="g" :value="g">{{ g }}</option>
          </select>
          <input class="input" style="width: 84px" type="number" v-model.number="editor.weeks" placeholder="周数" />
        </div>
        <input class="input" style="width: 100%; margin-bottom: 14px" v-model="editor.description" placeholder="描述（可选）" />

        <div v-for="(d, di) in editor.days" :key="di" class="set-card" style="box-shadow: none; border: 1px solid var(--line); padding: 14px">
          <div class="row between">
            <div class="row" style="gap: 8px">
              <span class="tag">第 {{ di + 1 }} 天</span>
              <input class="input sm" style="width: 150px" v-model="d.title" placeholder="如 推日 / 胸+三头" />
              <label class="muted" style="display: flex; align-items: center; gap: 4px">
                <input type="checkbox" v-model="d.isRest" /> 休息日
              </label>
            </div>
            <div class="row" style="gap: 6px">
              <button class="btn sm ghost" @click="pickerTarget = di">＋ 动作</button>
              <button class="btn sm danger" @click="editor.days.splice(di, 1)">删当天</button>
            </div>
          </div>
          <div v-if="d.exercises.length" class="table-wrap" style="margin-top: 8px">
            <table class="table">
              <thead><tr><th>动作</th><th style="width: 84px">组数</th><th style="width: 100px">次数</th><th style="width: 64px"></th></tr></thead>
              <tbody>
                <tr v-for="(e, ei) in d.exercises" :key="ei">
                  <td>{{ e.exerciseName }} <span class="muted">{{ e.primaryMuscle }}</span></td>
                  <td><input class="input sm" style="width: 64px" type="number" v-model.number="e.targetSets" /></td>
                  <td><input class="input sm" style="width: 84px" v-model="e.targetReps" placeholder="8-12" /></td>
                  <td><button class="btn sm danger" @click="d.exercises.splice(ei, 1)">移除</button></td>
                </tr>
              </tbody>
            </table>
          </div>
          <p v-else class="muted" style="margin: 10px 0 0">暂无动作</p>
        </div>

        <button class="btn ghost block" @click="editor.days.push({ title: '', isRest: false, exercises: [] })">＋ 添加一天</button>
      </div>
    </div>

    <ExercisePicker v-if="pickerTarget !== null" @pick="onPick" @close="pickerTarget = null" />
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { listPlans, createPlan, getPlan, updatePlan, activatePlan, deletePlan } from '../api/plan'
import { createWorkoutFromPlan } from '../api/workout'
import ExercisePicker from '../components/ExercisePicker.vue'
import PageHeader from '../components/PageHeader.vue'
import { toast } from '../utils/toast'
import { ClipboardList, Plus, Play } from 'lucide-vue-next'

const router = useRouter()
const GOALS = ['增肌', '减脂', '力量', '耐力', '综合']
const plans = ref([])
const detail = ref(null)
const editor = ref(null)
const pickerTarget = ref(null)
const saving = ref(false)

const statusLabel = (s) => ({ DRAFT: '草稿', ACTIVE: '进行中', COMPLETED: '已完成', ARCHIVED: '已归档' }[s] || s)

async function load() {
  plans.value = await listPlans()
}

function openCreate() {
  editor.value = {
    id: null,
    name: '',
    goal: '增肌',
    weeks: 4,
    description: '',
    days: [{ title: '', isRest: false, exercises: [] }],
  }
}

async function openEdit(id) {
  const data = await getPlan(id)
  editor.value = {
    id: data.plan.id,
    name: data.plan.name,
    goal: data.plan.goal || '综合',
    weeks: data.plan.weeks,
    description: data.plan.description || '',
    days: data.days.map((d) => ({
      title: d.title || '',
      isRest: !!d.isRest,
      exercises: d.exercises.map((e) => ({
        exerciseId: e.exerciseId,
        exerciseName: e.exerciseName,
        primaryMuscle: e.primaryMuscle,
        targetSets: e.targetSets,
        targetReps: e.targetReps || '',
      })),
    })),
  }
}

function onPick(e) {
  const day = editor.value.days[pickerTarget.value]
  day.exercises.push({
    exerciseId: e.id,
    exerciseName: e.name,
    primaryMuscle: e.primaryMuscle,
    targetSets: 3,
    targetReps: '8-12',
  })
  pickerTarget.value = null
}

async function save() {
  if (!editor.value.name.trim()) {
    toast('请填写计划名称', 'error')
    return
  }
  saving.value = true
  try {
    const payload = {
      name: editor.value.name,
      goal: editor.value.goal,
      weeks: editor.value.weeks || null,
      description: editor.value.description || null,
      days: editor.value.days.map((d, i) => ({
        dayIndex: i + 1,
        title: d.title || null,
        isRest: d.isRest,
        exercises: d.isRest
          ? []
          : d.exercises.map((e) => ({
              exerciseId: e.exerciseId,
              targetSets: e.targetSets,
              targetReps: e.targetReps || null,
            })),
      })),
    }
    if (editor.value.id) {
      await updatePlan(editor.value.id, payload)
    } else {
      await createPlan(payload)
    }
    editor.value = null
    await load()
  } finally {
    saving.value = false
  }
}

async function view(id) {
  detail.value = await getPlan(id)
}

async function startFromDay(d) {
  const w = await createWorkoutFromPlan({ planId: detail.value.plan.id, dayId: d.id })
  detail.value = null
  toast('已按计划创建训练，目标已预填', 'success')
  router.push(`/workouts/${w.id}`)
}

async function activate(id) {
  await activatePlan(id)
  await load()
}

async function remove(id) {
  if (!confirm('确定删除该计划？')) return
  await deletePlan(id)
  await load()
}

onMounted(load)
</script>
