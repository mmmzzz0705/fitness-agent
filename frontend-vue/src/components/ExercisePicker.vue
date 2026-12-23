<template>
  <div class="modal-mask" @click.self="$emit('close')">
    <div class="modal">
      <div class="row between" style="margin-bottom: 12px">
        <b style="font-size: 16px">添加动作</b>
        <button class="btn sm ghost" @click="$emit('close')">关闭</button>
      </div>
      <input
        class="input"
        style="width: 100%; margin-bottom: 10px"
        v-model="kw"
        placeholder="搜索动作（中文 / 英文，如 卧推）"
        @keyup.enter="load"
      />
      <div class="chips" style="margin-bottom: 8px">
        <span class="chip" :class="{ on: !bodyPart }" @click="selectBody('')">全部</span>
        <span v-for="b in BODY_PART_LIST" :key="b" class="chip" :class="{ on: bodyPart === b }" @click="selectBody(b)">{{ b }}</span>
      </div>
      <div v-if="bodyPart" class="chips" style="margin-bottom: 6px">
        <span class="chip" :class="{ on: !subMuscle }" @click="subMuscle = ''">全部{{ bodyPart }}</span>
        <span v-for="s in BODY_PARTS[bodyPart]" :key="s" class="chip" :class="{ on: subMuscle === s }" @click="subMuscle = s">{{ s }}</span>
      </div>
      <div class="chips" style="margin-bottom: 10px">
        <span
          v-for="g in EQUIPMENT_GROUPS"
          :key="g.key"
          class="chip"
          :class="{ on: equipmentGroup === g.key }"
          @click="equipmentGroup = g.key"
        >{{ g.label }}</span>
      </div>

      <div v-for="g in visibleGroups" :key="g.title">
        <div class="group-title">{{ g.title }} · {{ g.list.length }} 个</div>
        <div v-for="e in g.list" :key="e.id" class="exercise-item" @click="$emit('pick', e)">
          <img v-if="e.imageUrl" :src="e.imageUrl" @error="e.imageUrl = ''" />
          <div v-else class="ph"></div>
          <div style="flex: 1; min-width: 0">
            <div style="font-weight: 600; font-size: 14px">{{ e.name }}</div>
            <div class="muted" style="font-size: 12px">{{ e.nameEn }} · {{ e.equipment }}</div>
          </div>
          <span class="btn sm" style="pointer-events: none">＋</span>
        </div>
      </div>
      <div v-if="!visibleGroups.length" class="empty">无匹配动作</div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { getPicker } from '../api/exercise'
import { BODY_PARTS, BODY_PART_LIST, EQUIPMENT_GROUPS, inEquipmentGroup } from '../constants'

defineEmits(['pick', 'close'])

const kw = ref('')
const bodyPart = ref('')
const subMuscle = ref('')
const equipmentGroup = ref('')
const rawGroups = ref([])

const flat = computed(() => rawGroups.value.flatMap((g) => g.list || []))

const visibleGroups = computed(() => {
  const filtered = flat.value.filter(
    (e) =>
      (!bodyPart.value || e.bodyPart === bodyPart.value) &&
      (!subMuscle.value || e.subMuscle === subMuscle.value) &&
      inEquipmentGroup(e.equipment, equipmentGroup.value)
  )
  const map = new Map()
  for (const e of filtered) {
    const key = `${e.bodyPart || '其他'} · ${e.subMuscle || '其他'}`
    if (!map.has(key)) map.set(key, [])
    map.get(key).push(e)
  }
  return [...map.entries()].map(([title, list]) => ({ title, list }))
})

function selectBody(b) {
  bodyPart.value = b
  subMuscle.value = ''
}

async function load() {
  rawGroups.value = await getPicker(kw.value)
}

onMounted(load)
</script>
