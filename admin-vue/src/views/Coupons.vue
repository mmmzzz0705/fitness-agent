<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button type="primary" @click="openCreate">新增优惠券</el-button>
    </div>
    <el-table :data="list" v-loading="loading" stripe>
      <el-table-column prop="id" label="ID" width="60" />
      <el-table-column prop="name" label="名称" min-width="150" />
      <el-table-column label="类型" width="110">
        <template #default="{ row }">{{ typeLabel(row.type) }}</template>
      </el-table-column>
      <el-table-column label="规则" min-width="170">
        <template #default="{ row }">
          <span v-if="row.type === 'DISCOUNT'">满 {{ row.thresholdAmount }} 打 {{ Number(row.discountRate) * 10 }} 折（封顶 {{ row.maxDiscount ?? '无' }}）</span>
          <span v-else>满 {{ row.thresholdAmount }} 减 {{ row.discountAmount }}</span>
        </template>
      </el-table-column>
      <el-table-column label="已领/总量" width="110">
        <template #default="{ row }">{{ row.claimed }} / {{ row.total === 0 ? '不限' : row.total }}</template>
      </el-table-column>
      <el-table-column prop="perUserLimit" label="每人限领" width="90" />
      <el-table-column prop="validDays" label="有效天数" width="90" />
      <el-table-column label="状态" width="80">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '启用' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="90">
        <template #default="{ row }">
          <el-button size="small" @click="openEdit(row)">编辑</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialog" :title="form.id ? '编辑优惠券' : '新增优惠券'" width="620px">
      <el-form label-width="100px">
        <el-form-item label="名称"><el-input v-model.trim="form.name" maxlength="80" /></el-form-item>
        <el-form-item label="类型">
          <el-select v-model="form.type" style="width: 100%">
            <el-option label="满减 FULL_REDUCTION" value="FULL_REDUCTION" />
            <el-option label="无门槛 NO_THRESHOLD" value="NO_THRESHOLD" />
            <el-option label="折扣 DISCOUNT" value="DISCOUNT" />
          </el-select>
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="使用门槛">
              <el-input-number v-model="form.thresholdAmount" :min="0" :precision="2" :controls="false" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12" v-if="form.type !== 'DISCOUNT'">
            <el-form-item label="减免金额">
              <el-input-number v-model="form.discountAmount" :min="0.01" :precision="2" :controls="false" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12" v-if="form.type === 'DISCOUNT'">
            <el-form-item label="折扣率">
              <el-input-number v-model="form.discountRate" :min="0.01" :max="0.99" :step="0.05" :precision="2" :controls="false" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12" v-if="form.type === 'DISCOUNT'">
            <el-form-item label="封顶金额">
              <el-input-number v-model="form.maxDiscount" :min="0" :precision="2" :controls="false" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="发行总量"><el-input-number v-model="form.total" :min="0" style="width: 100%" /></el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="每人限领"><el-input-number v-model="form.perUserLimit" :min="1" style="width: 100%" /></el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="有效天数"><el-input-number v-model="form.validDays" :min="1" style="width: 100%" /></el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="状态">
              <el-switch v-model="form.status" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="开始时间">
              <el-date-picker v-model="form.startTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="结束时间">
              <el-date-picker v-model="form.endTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>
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
import { ElMessage } from 'element-plus'
import { listCoupons, createCoupon, updateCoupon } from '../api/admin'

const list = ref([])
const loading = ref(false)
const dialog = ref(false)
const saving = ref(false)
const form = ref(emptyForm())

function emptyForm() {
  const pad = (n) => String(n).padStart(2, '0')
  const fmt = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:00`
  const now = new Date()
  return {
    id: null, name: '', type: 'FULL_REDUCTION', thresholdAmount: 99, discountAmount: 10,
    discountRate: 0.85, maxDiscount: 20, total: 100, perUserLimit: 1, validDays: 7,
    startTime: fmt(now), endTime: fmt(new Date(now.getTime() + 30 * 24 * 3600 * 1000)), status: 1,
  }
}

function typeLabel(t) {
  return { FULL_REDUCTION: '满减', NO_THRESHOLD: '无门槛', DISCOUNT: '折扣' }[t] || t
}

async function load() {
  loading.value = true
  try {
    list.value = await listCoupons()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

function openCreate() {
  form.value = emptyForm()
  dialog.value = true
}

function openEdit(row) {
  form.value = {
    ...row,
    thresholdAmount: Number(row.thresholdAmount),
    discountAmount: row.discountAmount == null ? 10 : Number(row.discountAmount),
    discountRate: row.discountRate == null ? 0.85 : Number(row.discountRate),
    maxDiscount: row.maxDiscount == null ? 20 : Number(row.maxDiscount),
  }
  dialog.value = true
}

async function save() {
  const f = form.value
  if (!f.name) return ElMessage.warning('请填写名称')
  if (!f.startTime || !f.endTime) return ElMessage.warning('请选择起止时间')
  saving.value = true
  try {
    const payload = {
      name: f.name, type: f.type, thresholdAmount: f.thresholdAmount,
      discountAmount: f.type === 'DISCOUNT' ? null : f.discountAmount,
      discountRate: f.type === 'DISCOUNT' ? f.discountRate : null,
      maxDiscount: f.type === 'DISCOUNT' ? f.maxDiscount : null,
      total: f.total, perUserLimit: f.perUserLimit, validDays: f.validDays,
      startTime: f.startTime, endTime: f.endTime, status: f.status,
    }
    if (f.id) await updateCoupon(f.id, payload)
    else await createCoupon(payload)
    ElMessage.success('保存成功')
    dialog.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>
