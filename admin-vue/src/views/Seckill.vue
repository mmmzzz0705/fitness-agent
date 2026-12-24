<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button type="primary" @click="openCreate">新增秒杀场次</el-button>
      <span class="muted">预热会把活动剩余库存写入 Redis 并生成动态入口，压测/开抢前执行</span>
    </div>

    <div v-loading="loading">
      <el-card v-for="s in sessions" :key="s.session.id" style="margin-bottom: 14px" shadow="never">
        <div style="display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 8px">
          <div>
            <b style="font-size: 15px">{{ s.session.name }}</b>
            <el-tag size="small" :type="phaseType(s.phase)" style="margin-left: 8px">{{ phaseLabel(s.phase) }}</el-tag>
            <span class="muted" style="margin-left: 10px">{{ s.session.startTime }} ~ {{ s.session.endTime }}</span>
          </div>
          <el-button size="small" @click="openEdit(s)">编辑场次</el-button>
        </div>
        <el-table :data="s.items" size="small" style="margin-top: 10px">
          <el-table-column prop="id" label="活动商品ID" width="100" />
          <el-table-column prop="skuId" label="SKU ID" width="90" />
          <el-table-column prop="seckillPrice" label="秒杀价" width="100" />
          <el-table-column prop="stock" label="活动库存" width="90" />
          <el-table-column prop="sold" label="已售" width="80" />
          <el-table-column prop="limitPerUser" label="限购" width="70" />
          <el-table-column label="状态" width="80">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '启用' : '停用' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="120">
            <template #default="{ row }">
              <el-button size="small" type="warning" @click="preheat(row)">预热</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
      <el-empty v-if="!loading && !sessions.length" description="暂无秒杀场次" />
    </div>

    <el-dialog v-model="dialog" :title="form.id ? '编辑秒杀场次' : '新增秒杀场次'" width="860px" top="5vh">
      <el-form label-width="90px">
        <el-form-item label="场次名称"><el-input v-model.trim="form.name" maxlength="80" /></el-form-item>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="开始时间">
              <el-date-picker v-model="form.startTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss"
                              style="width: 100%" placeholder="选择开始时间" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="结束时间">
              <el-date-picker v-model="form.endTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss"
                              style="width: 100%" placeholder="选择结束时间" />
            </el-form-item>
          </el-col>
        </el-row>
        <div style="display: flex; justify-content: space-between; align-items: center; margin: 4px 0 8px">
          <b>秒杀商品</b>
          <el-button size="small" @click="addItem">+ 添加商品</el-button>
        </div>
        <el-table :data="form.items" size="small" border>
          <el-table-column label="SKU" min-width="230">
            <template #default="{ row }">
              <el-select v-model="row.skuId" filterable placeholder="选择 SKU" size="small" style="width: 100%">
                <el-option v-for="o in skuOptions" :key="o.value" :label="o.label" :value="o.value" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="秒杀价" width="110">
            <template #default="{ row }"><el-input-number v-model="row.seckillPrice" :min="0.01" :precision="2" :controls="false" size="small" style="width: 90px" /></template>
          </el-table-column>
          <el-table-column label="活动库存" width="100">
            <template #default="{ row }"><el-input-number v-model="row.stock" :min="1" :controls="false" size="small" style="width: 80px" /></template>
          </el-table-column>
          <el-table-column label="每人限购" width="100">
            <template #default="{ row }"><el-input-number v-model="row.limitPerUser" :min="1" :controls="false" size="small" style="width: 80px" /></template>
          </el-table-column>
          <el-table-column label="" width="60">
            <template #default="{ $index }">
              <el-button size="small" type="danger" link @click="form.items.splice($index, 1)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  listSeckill, createSeckill, updateSeckill, preheatSeckill, listProducts, getProduct,
} from '../api/admin'

const sessions = ref([])
const loading = ref(false)
const dialog = ref(false)
const saving = ref(false)
const skuOptions = ref([])
const form = ref({ id: null, name: '', startTime: '', endTime: '', items: [] })

function phaseLabel(p) {
  return { ACTIVE: '进行中', UPCOMING: '即将开始', ENDED: '已结束' }[p] || p
}
function phaseType(p) {
  return { ACTIVE: 'success', UPCOMING: 'warning', ENDED: 'info' }[p] || 'info'
}

async function load() {
  loading.value = true
  try {
    sessions.value = await listSeckill()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function loadSkuOptions() {
  if (skuOptions.value.length) return
  try {
    const page = await listProducts({ page: 1, size: 100 })
    const options = []
    for (const p of page.list || []) {
      try {
        const detail = await getProduct(p.id)
        for (const s of detail.skus || []) {
          options.push({ value: s.id, label: `#${s.id} ${p.name} / ${s.name}（库存 ${s.stock}）` })
        }
      } catch (e) { /* 忽略单个商品 */ }
    }
    skuOptions.value = options
  } catch (e) {
    skuOptions.value = []
  }
}

async function openCreate() {
  await loadSkuOptions()
  const now = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  const fmt = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:00`
  form.value = {
    id: null, name: '', startTime: fmt(now),
    endTime: fmt(new Date(now.getTime() + 24 * 3600 * 1000)),
    items: [{ id: null, skuId: null, seckillPrice: 9.9, stock: 100, limitPerUser: 1 }],
  }
  dialog.value = true
}

async function openEdit(s) {
  await loadSkuOptions()
  form.value = {
    id: s.session.id, name: s.session.name, startTime: s.session.startTime, endTime: s.session.endTime,
    items: (s.items || []).map((i) => ({
      id: i.id, skuId: i.skuId, seckillPrice: Number(i.seckillPrice), stock: i.stock, limitPerUser: i.limitPerUser,
    })),
  }
  dialog.value = true
}

function addItem() {
  form.value.items.push({ id: null, skuId: null, seckillPrice: 9.9, stock: 100, limitPerUser: 1 })
}

async function save() {
  const f = form.value
  if (!f.name) return ElMessage.warning('请填写场次名称')
  if (!f.startTime || !f.endTime) return ElMessage.warning('请选择开始和结束时间')
  if (!f.items.length) return ElMessage.warning('至少添加一个秒杀商品')
  for (const it of f.items) {
    if (!it.skuId) return ElMessage.warning('请为每个秒杀商品选择 SKU')
    if (!(it.seckillPrice > 0)) return ElMessage.warning('秒杀价必须大于 0')
    if (!(it.stock >= 1)) return ElMessage.warning('活动库存至少为 1')
    if (!(it.limitPerUser >= 1)) return ElMessage.warning('限购至少为 1')
  }
  saving.value = true
  try {
    const payload = { name: f.name, startTime: f.startTime, endTime: f.endTime, status: 1, items: f.items }
    if (f.id) await updateSeckill(f.id, payload)
    else await createSeckill(payload)
    ElMessage.success('保存成功')
    dialog.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = false
  }
}

async function preheat(row) {
  try {
    const res = await preheatSeckill(row.id)
    ElMessageBox.alert(
      `活动商品 #${res.itemId} 预热完成：Redis 剩余库存 ${res.remaining}，动态路径 token：${res.pathToken}`,
      '预热成功', { type: 'success' },
    )
    load()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

onMounted(load)
</script>
