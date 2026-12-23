<template>
  <div>
    <div class="row between" style="margin-bottom: 16px">
      <div>
        <h2 style="font-size: 20px; margin: 0">训练记录</h2>
        <div class="muted">共 {{ total }} 次训练</div>
      </div>
      <button class="btn" :disabled="starting" @click="startWorkout">{{ starting ? '创建中...' : '▶ 开始训练' }}</button>
    </div>

    <div v-if="loading" class="panel" style="padding: 16px 18px">
      <div v-for="i in 4" :key="i" class="skeleton" style="height: 44px; margin-bottom: 10px"></div>
    </div>
    <div v-else class="panel" style="padding: 8px 18px">
      <div v-if="!list.length" class="empty"><span class="ic">▤</span>还没有训练记录，点右上角「开始训练」</div>
      <div v-else class="list">
        <div v-for="w in list" :key="w.id" class="li" @click="$router.push(`/workouts/${w.id}`)">
          <span class="dot">▤</span>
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
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { listWorkouts, createWorkout, deleteWorkout } from '../api/workout'

const router = useRouter()
const list = ref([])
const total = ref(0)
const page = ref(1)
const size = 10
const starting = ref(false)
const loading = ref(true)

const fmtTime = (s) => (s ? s.replace('T', ' ').slice(0, 16) : '-')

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
