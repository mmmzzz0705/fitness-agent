<template>
  <div>
    <PageHeader title="动作库" :subtitle="`共 ${total} 个动作 · 按肌群与器械快速找到适合你的动作`" :icon="LibraryBig">
      <button class="btn" @click="openCreate"><Plus :size="15" :stroke-width="2.4" />新建动作</button>
    </PageHeader>

    <div class="panel" style="padding: 14px 16px">
      <div class="row" style="margin-bottom: 10px">
        <input class="input grow" v-model="keyword" placeholder="搜索动作名（中文 / 英文，如 卧推）" @keyup.enter="search(1)" />
        <select class="input" v-model="equipment" @change="search(1)">
          <option value="">全部具体器械</option>
          <option v-for="e in equipmentOptions" :key="e" :value="e">{{ e }}</option>
        </select>
      </div>
      <div class="chips" style="margin-bottom: 8px">
        <span
          v-for="g in EQUIPMENT_GROUPS"
          :key="g.key"
          class="chip"
          :class="{ on: equipmentGroup === g.key }"
          @click="selectEquipmentGroup(g.key)"
        >{{ g.label }}</span>
      </div>
      <div class="chips" style="margin-bottom: 8px">
        <span class="chip" :class="{ on: !bodyPart }" @click="selectBody('')">全部部位</span>
        <span v-for="b in BODY_PART_LIST" :key="b" class="chip" :class="{ on: bodyPart === b }" @click="selectBody(b)">{{ b }}</span>
      </div>
      <div v-if="bodyPart" class="chips">
        <span class="chip" :class="{ on: !subMuscle }" @click="selectSub('')">全部{{ bodyPart }}</span>
        <span v-for="s in BODY_PARTS[bodyPart]" :key="s" class="chip" :class="{ on: subMuscle === s }" @click="selectSub(s)">{{ s }}</span>
      </div>
    </div>

    <div v-if="loading" class="grid">
      <div v-for="i in 8" :key="i" class="skeleton" style="height: 220px"></div>
    </div>
    <div v-else-if="!list.length" class="panel empty"><span class="ic"><SearchX :size="34" :stroke-width="1.5" /></span>没有匹配的动作，换个关键词或器械分类试试</div>
    <div v-else class="grid">
      <div v-for="e in list" :key="e.id" class="ex-card" @click="openDetail(e)">
        <div class="thumb">
          <img v-if="e.imageUrl" :src="e.imageUrl" @error="e.imageUrl = ''" />
        </div>
        <div class="info">
          <div class="name">{{ e.name }}</div>
          <div class="muted" style="font-size: 12px">{{ e.nameEn }}</div>
          <div class="tags">
            <span class="tag">{{ e.bodyPart || e.primaryMuscle }}</span>
            <span class="tag b">{{ e.subMuscle || '-' }}</span>
            <span class="tag gray">{{ e.equipment }}</span>
          </div>
        </div>
      </div>
    </div>

    <div class="row" style="justify-content: center; margin-top: 16px">
      <button class="btn ghost sm" :disabled="page <= 1" @click="search(page - 1)">上一页</button>
      <span class="muted">第 {{ page }} / {{ Math.max(1, Math.ceil(total / size)) }} 页</span>
      <button class="btn ghost sm" :disabled="page * size >= total" @click="search(page + 1)">下一页</button>
    </div>

    <div v-if="detail" class="modal-mask" @click.self="detail = null">
      <div class="modal">
        <div class="row between">
          <b style="font-size: 16px">{{ detail.name }}</b>
          <button class="btn sm ghost" @click="detail = null">关闭</button>
        </div>
        <div class="muted" style="margin: 8px 0 14px">
          {{ detail.nameEn }}<br />
          {{ detail.bodyPart }} · {{ detail.subMuscle }}
          <span v-if="detail.secondaryMuscles"> · 协同：{{ detail.secondaryMuscles }}</span>
          · {{ detail.equipment }}
        </div>
        <img
          v-if="detail.videoUrl || detail.imageUrl"
          :src="detail.videoUrl || detail.imageUrl"
          style="width: 100%; max-height: 320px; object-fit: contain; border-radius: 12px; background: var(--surface-2)"
          @error="detail.videoUrl = ''; detail.imageUrl = ''"
        />
        <div v-if="detail.instructions" class="instructions">{{ detail.instructions }}</div>
      </div>
    </div>

    <!-- 新建自定义动作 -->
    <div v-if="showCreate" class="modal-mask" @click.self="showCreate = false">
      <div class="modal" style="width: 560px">
        <div class="row between" style="margin-bottom: 14px">
          <b style="font-size: 16px">新建动作</b>
          <button class="btn sm ghost" @click="showCreate = false">取消</button>
        </div>
        <div class="row" style="gap: 10px">
          <input class="input grow" v-model="newEx.name" placeholder="动作名称（必填），如 坐姿绳索划船" />
        </div>
        <div class="row" style="gap: 10px; margin-top: 10px">
          <select class="input" style="flex: 1" v-model="newEx.bodyPart" @change="onBodyChange">
            <option v-for="b in BODY_PART_LIST" :key="b" :value="b">{{ b }}</option>
          </select>
          <select class="input" style="flex: 1" v-model="newEx.subMuscle">
            <option v-for="s in BODY_PARTS[newEx.bodyPart]" :key="s" :value="s">{{ s }}</option>
          </select>
          <select class="input" style="flex: 1" v-model="newEx.equipment">
            <option v-for="e in EQUIPMENT_LIST" :key="e" :value="e">{{ e }}</option>
          </select>
        </div>
        <textarea
          class="input"
          style="width: 100%; height: 120px; padding: 10px 12px; margin-top: 10px; resize: vertical; line-height: 1.6"
          v-model="newEx.instructions"
          placeholder="动作要领（可选，每行一步）"
        ></textarea>
        <div class="row" style="justify-content: flex-end; margin-top: 14px">
          <button class="btn" :disabled="creating" @click="saveCustom">{{ creating ? '保存中...' : '保存动作' }}</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { listExercises, createExercise } from '../api/exercise'
import { BODY_PARTS, BODY_PART_LIST, EQUIPMENT_LIST, EQUIPMENT_GROUPS, equipmentGroupItems } from '../constants'
import { toast } from '../utils/toast'
import PageHeader from '../components/PageHeader.vue'
import { LibraryBig, Plus, SearchX } from 'lucide-vue-next'

const list = ref([])
const total = ref(0)
const page = ref(1)
const size = 24
const keyword = ref('')
const bodyPart = ref('')
const subMuscle = ref('')
const equipment = ref('')
const equipmentGroup = ref('')
const equipmentOptions = computed(() => {
  const items = equipmentGroupItems(equipmentGroup.value)
  return items.length ? items : EQUIPMENT_LIST
})

function selectEquipmentGroup(key) {
  equipmentGroup.value = key
  if (key && equipment.value && !equipmentGroupItems(key).includes(equipment.value)) {
    equipment.value = ''
  }
  search(1)
}
const detail = ref(null)
const loading = ref(true)
const showCreate = ref(false)
const creating = ref(false)
const newEx = reactive({ name: '', bodyPart: '胸', subMuscle: '中胸', equipment: '徒手', instructions: '' })

function openCreate() {
  Object.assign(newEx, { name: '', bodyPart: '胸', subMuscle: '中胸', equipment: '徒手', instructions: '' })
  showCreate.value = true
}

function onBodyChange() {
  newEx.subMuscle = BODY_PARTS[newEx.bodyPart]?.[0] || ''
}

async function saveCustom() {
  if (!newEx.name.trim()) {
    toast('请填写动作名称', 'error')
    return
  }
  creating.value = true
  try {
    await createExercise({
      name: newEx.name.trim(),
      primaryMuscle: newEx.subMuscle || newEx.bodyPart,
      bodyPart: newEx.bodyPart,
      subMuscle: newEx.subMuscle || null,
      equipment: newEx.equipment,
      category: 'strength',
      instructions: newEx.instructions || null,
    })
    toast('已创建自定义动作', 'success')
    showCreate.value = false
    await search(1)
  } finally {
    creating.value = false
  }
}

function selectBody(b) {
  bodyPart.value = b
  subMuscle.value = ''
  search(1)
}

function selectSub(s) {
  subMuscle.value = s
  search(1)
}

async function search(p = 1) {
  page.value = p
  loading.value = true
  try {
    const data = await listExercises({
      keyword: keyword.value || undefined,
      bodyPart: bodyPart.value || undefined,
      subMuscle: subMuscle.value || undefined,
      equipment: equipment.value || undefined,
      equipmentGroup: equipmentGroup.value || undefined,
      page: p,
      size,
    })
    list.value = data.list
    total.value = data.total
  } finally {
    loading.value = false
  }
}

function openDetail(e) {
  detail.value = { ...e }
}

onMounted(() => search(1))
</script>

<style scoped>
.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(210px, 1fr));
  gap: 14px;
}
.ex-card {
  background: var(--surface);
  border-radius: var(--radius-l);
  overflow: hidden;
  box-shadow: var(--shadow-card);
  cursor: pointer;
  transition: transform .15s, box-shadow .15s;
}
.ex-card:hover { transform: translateY(-2px); box-shadow: 0 8px 24px rgba(16, 24, 40, .1); }
.thumb { height: 130px; background: var(--surface-2); display: flex; align-items: center; justify-content: center; }
.thumb img { width: 100%; height: 100%; object-fit: cover; }
.info { padding: 12px; }
.name { font-size: 14px; font-weight: 600; margin-bottom: 2px; }
.tags { display: flex; gap: 6px; margin-top: 8px; flex-wrap: wrap; }
.instructions {
  white-space: pre-wrap;
  font-size: 13px;
  line-height: 1.8;
  color: var(--ink-2);
  background: var(--surface-2);
  padding: 14px;
  border-radius: 12px;
  margin-top: 14px;
}
</style>
