<template>
  <div class="page-card">
    <div class="toolbar">
      <el-select v-model="filter.categoryId" clearable placeholder="全部分类" style="width: 150px" @change="load">
        <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
      </el-select>
      <el-input v-model.trim="filter.keyword" clearable placeholder="商品名称" style="width: 200px" @keyup.enter="load" />
      <el-button @click="load">查询</el-button>
      <el-button type="primary" @click="openCreate">新增商品</el-button>
    </div>

    <el-table :data="list" v-loading="loading" stripe>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column label="商品" min-width="200">
        <template #default="{ row }">
          <div style="display: flex; align-items: center; gap: 8px">
            <img v-if="row.coverUrl" :src="row.coverUrl" style="width: 36px; height: 36px; border-radius: 6px; object-fit: contain; background: #fff3ea" />
            <div>
              <div style="font-weight: 600">{{ row.name }}</div>
              <div class="muted">{{ row.subtitle || '—' }}</div>
            </div>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="分类" width="110">
        <template #default="{ row }">{{ categoryName(row.categoryId) }}</template>
      </el-table-column>
      <el-table-column label="类型" width="100">
        <template #default="{ row }">
          <el-tag :type="row.productType === 'VIRTUAL' ? 'warning' : 'primary'" size="small">
            {{ row.productType === 'VIRTUAL' ? (row.virtualType || '虚拟') : '实物' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="sales" label="销量" width="80" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">{{ row.status === 1 ? '上架' : '下架' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="170">
        <template #default="{ row }">
          <el-button size="small" @click="openEdit(row.id)">编辑</el-button>
          <el-button v-if="row.status === 1" size="small" type="danger" @click="offShelf(row)">下架</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialog" :title="form.id ? '编辑商品' : '新增商品'" width="820px" top="4vh">
      <el-form label-width="90px">
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="名称"><el-input v-model.trim="form.name" maxlength="120" /></el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="分类">
              <el-select v-model="form.categoryId" style="width: 100%">
                <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="副标题"><el-input v-model.trim="form.subtitle" maxlength="200" /></el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="封面图"><el-input v-model.trim="form.coverUrl" placeholder="/mall/xxx.svg 或 https://..." /></el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="商品类型">
              <el-select v-model="form.productType" style="width: 100%">
                <el-option label="实物 PHYSICAL" value="PHYSICAL" />
                <el-option label="虚拟 VIRTUAL" value="VIRTUAL" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12" v-if="form.productType === 'VIRTUAL'">
            <el-form-item label="虚拟类型">
              <el-select v-model="form.virtualType" style="width: 100%">
                <el-option label="会员 MEMBERSHIP" value="MEMBERSHIP" />
                <el-option label="课程 COURSE" value="COURSE" />
                <el-option label="训练计划 PLAN" value="PLAN" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12" v-if="form.productType === 'VIRTUAL' && form.virtualType === 'MEMBERSHIP'">
            <el-form-item label="会员天数"><el-input-number v-model="form.membershipDays" :min="1" /></el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="状态">
              <el-switch v-model="form.status" :active-value="1" :inactive-value="0" active-text="上架" inactive-text="下架" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="描述">
              <el-input v-model="form.description" type="textarea" :rows="2" />
            </el-form-item>
          </el-col>
        </el-row>

        <div style="display: flex; justify-content: space-between; align-items: center; margin: 6px 0 8px">
          <b>SKU 规格</b>
          <el-button size="small" @click="addSku">+ 添加 SKU</el-button>
        </div>
        <el-table :data="form.skus" size="small" border>
          <el-table-column label="规格名" min-width="120">
            <template #default="{ row }"><el-input v-model.trim="row.name" size="small" /></template>
          </el-table-column>
          <el-table-column label="售价" width="100">
            <template #default="{ row }"><el-input-number v-model="row.price" :min="0.01" :precision="2" :controls="false" size="small" style="width: 84px" /></template>
          </el-table-column>
          <el-table-column label="原价" width="100">
            <template #default="{ row }"><el-input-number v-model="row.originalPrice" :min="0" :precision="2" :controls="false" size="small" style="width: 84px" /></template>
          </el-table-column>
          <el-table-column label="库存" width="90">
            <template #default="{ row }"><el-input-number v-model="row.stock" :min="0" :controls="false" size="small" style="width: 74px" /></template>
          </el-table-column>
          <el-table-column label="规格 JSON" min-width="150">
            <template #default="{ row }"><el-input v-model.trim="row.spec" size="small" placeholder='{"口味":"香草"}' /></template>
          </el-table-column>
          <el-table-column label="" width="60">
            <template #default="{ $index }">
              <el-button size="small" type="danger" link @click="form.skus.splice($index, 1)">删除</el-button>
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
  listCategories, listProducts, getProduct, createProduct, updateProduct, offShelfProduct,
} from '../api/admin'

const categories = ref([])
const list = ref([])
const loading = ref(false)
const dialog = ref(false)
const saving = ref(false)
const filter = ref({ categoryId: null, keyword: '' })
const form = ref(emptyForm())

function emptyForm() {
  return {
    id: null, categoryId: null, name: '', subtitle: '', description: '', coverUrl: '', images: '[]',
    productType: 'PHYSICAL', virtualType: 'MEMBERSHIP', membershipDays: 30, status: 1, skus: [],
  }
}

function newSku() {
  return { id: null, name: '', spec: '{}', price: 9.9, originalPrice: null, stock: 100, imageUrl: '', status: 1 }
}

function categoryName(id) {
  return categories.value.find((c) => c.id === id)?.name || id
}

async function load() {
  loading.value = true
  try {
    const data = await listProducts({
      categoryId: filter.value.categoryId || undefined,
      keyword: filter.value.keyword || undefined,
      page: 1, size: 100,
    })
    list.value = data.list || []
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

function openCreate() {
  form.value = emptyForm()
  form.value.skus = [newSku()]
  dialog.value = true
}

async function openEdit(id) {
  try {
    const data = await getProduct(id)
    const p = data.product
    form.value = {
      id: p.id, categoryId: p.categoryId, name: p.name, subtitle: p.subtitle || '',
      description: p.description || '', coverUrl: p.coverUrl || '', images: p.images || '[]',
      productType: p.productType, virtualType: p.virtualType || 'MEMBERSHIP',
      membershipDays: p.membershipDays || 30, status: p.status,
      skus: (data.skus || []).map((s) => ({
        id: s.id, name: s.name, spec: s.spec || '{}', price: Number(s.price),
        originalPrice: s.originalPrice == null ? null : Number(s.originalPrice),
        stock: s.stock, imageUrl: s.imageUrl || '', status: s.status,
      })),
    }
    dialog.value = true
  } catch (e) {
    ElMessage.error(e.message)
  }
}

function addSku() {
  form.value.skus.push(newSku())
}

function validateForm() {
  const f = form.value
  if (!f.name) return '请填写商品名称'
  if (!f.categoryId) return '请选择分类'
  if (!f.skus.length) return '至少添加一个 SKU'
  for (const s of f.skus) {
    if (!s.name) return 'SKU 规格名不能为空'
    if (!(s.price > 0)) return `SKU「${s.name}」售价必须大于 0`
    if (s.stock == null || s.stock < 0) return `SKU「${s.name}」库存不能为负`
    try {
      JSON.parse(s.spec || '{}')
    } catch (e) {
      return `SKU「${s.name}」规格 JSON 格式不正确`
    }
  }
  if (f.productType === 'VIRTUAL' && !f.virtualType) return '请选择虚拟类型'
  if (f.productType === 'VIRTUAL' && f.virtualType === 'MEMBERSHIP' && !(f.membershipDays >= 1)) return '请填写会员天数'
  return ''
}

async function save() {
  const err = validateForm()
  if (err) return ElMessage.warning(err)
  saving.value = true
  try {
    const f = form.value
    const payload = {
      categoryId: f.categoryId, name: f.name, subtitle: f.subtitle || null,
      description: f.description || null, coverUrl: f.coverUrl || null, images: f.images || '[]',
      productType: f.productType,
      virtualType: f.productType === 'VIRTUAL' ? f.virtualType : null,
      membershipDays: f.productType === 'VIRTUAL' && f.virtualType === 'MEMBERSHIP' ? f.membershipDays : null,
      status: f.status,
      skus: f.skus.map((s) => ({
        id: s.id, name: s.name, spec: s.spec || '{}', price: s.price,
        originalPrice: s.originalPrice, stock: s.stock, imageUrl: s.imageUrl || null, status: s.status,
      })),
    }
    if (f.id) await updateProduct(f.id, payload)
    else await createProduct(payload)
    ElMessage.success('保存成功')
    dialog.value = false
    load()
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    saving.value = false
  }
}

async function offShelf(row) {
  try {
    await ElMessageBox.confirm(`确定下架「${row.name}」？`, '提示', { type: 'warning' })
    await offShelfProduct(row.id)
    ElMessage.success('已下架')
    load()
  } catch (e) {
    if (e !== 'cancel' && e !== 'close') ElMessage.error(e.message || '操作失败')
  }
}

onMounted(async () => {
  try {
    categories.value = await listCategories()
  } catch (e) {
    categories.value = []
  }
  load()
})
</script>
