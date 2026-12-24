<template>
  <div class="page-card">
    <div class="toolbar">
      <el-radio-group v-model="type" @change="load">
        <el-radio-button label="USER">用户黑名单</el-radio-button>
        <el-radio-button label="IP">IP 黑名单</el-radio-button>
      </el-radio-group>
      <el-input v-model.trim="value" :placeholder="type === 'USER' ? '用户 ID' : 'IP 地址'" style="width: 220px" />
      <el-button type="primary" @click="add">加入黑名单</el-button>
      <span class="muted">命中黑名单的用户/IP 秒杀下单会被 403 拦截</span>
    </div>
    <el-table :data="list" v-loading="loading" stripe>
      <el-table-column prop="value" label="值" />
      <el-table-column label="操作" width="100">
        <template #default="{ row }">
          <el-button size="small" type="danger" @click="remove(row.value)">移除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-empty v-if="!loading && !list.length" description="黑名单为空" />
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { listBlacklist, addBlacklist, removeBlacklist } from '../api/admin'

const type = ref('USER')
const value = ref('')
const list = ref([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const values = await listBlacklist(type.value)
    list.value = (values || []).map((v) => ({ value: v }))
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function add() {
  if (!value.value) return ElMessage.warning('请输入要拉黑的值')
  try {
    await addBlacklist({ type: type.value, value: value.value })
    ElMessage.success('已加入黑名单')
    value.value = ''
    load()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function remove(v) {
  try {
    await removeBlacklist(type.value, v)
    ElMessage.success('已移除')
    load()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

onMounted(load)
</script>
