<template>
  <div class="page-card">
    <div class="toolbar">
      <el-select v-model="status" clearable placeholder="全部状态" style="width: 160px" @change="load">
        <el-option v-for="(label, value) in STATUS" :key="value" :label="label" :value="value" />
      </el-select>
      <el-button @click="load">刷新</el-button>
    </div>
    <el-table :data="list" v-loading="loading" stripe>
      <el-table-column prop="refundNo" label="退款单号" width="200" />
      <el-table-column prop="orderNo" label="订单号" width="200" />
      <el-table-column prop="subOrderNo" label="子订单号" width="200" />
      <el-table-column prop="userId" label="用户" width="70" />
      <el-table-column label="金额" width="90">
        <template #default="{ row }">¥{{ Number(row.amount).toFixed(2) }}</template>
      </el-table-column>
      <el-table-column prop="reason" label="原因" min-width="150" />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 'SUCCESS' ? 'success' : row.status === 'REJECTED' ? 'info' : 'warning'">
            {{ STATUS[row.status] || row.status }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="160">
        <template #default="{ row }">
          <template v-if="row.status === 'APPLIED'">
            <el-button size="small" type="primary" @click="approve(row)">通过</el-button>
            <el-button size="small" type="danger" @click="reject(row)">驳回</el-button>
          </template>
          <span v-else class="muted">{{ row.rejectReason || '—' }}</span>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listRefunds, approveRefund, rejectRefund } from '../api/admin'

const STATUS = {
  APPLIED: '待审核', APPROVED: '已通过', REJECTED: '已驳回', REFUNDING: '退款中', SUCCESS: '已退款', FAILED: '失败',
}
const status = ref('')
const list = ref([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const data = await listRefunds({ status: status.value || undefined, page: 1, size: 50 })
    list.value = data.list || []
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function approve(row) {
  try {
    await ElMessageBox.confirm(`确认通过退款 ¥${Number(row.amount).toFixed(2)}？将调用支付渠道原路退回。`, '退款审核', { type: 'warning' })
    await approveRefund(row.refundNo)
    ElMessage.success('退款成功')
    load()
  } catch (e) {
    if (e !== 'cancel' && e !== 'close') ElMessage.error(e.message || '操作失败')
  }
}

async function reject(row) {
  try {
    const { value } = await ElMessageBox.prompt('请输入驳回原因', '驳回退款', {
      inputPlaceholder: '如：商品已发货，请先拒收',
      inputValidator: (v) => (v && v.trim() ? true : '请填写原因'),
    })
    await rejectRefund(row.refundNo, value.trim())
    ElMessage.success('已驳回')
    load()
  } catch (e) {
    if (e !== 'cancel' && e !== 'close') ElMessage.error(e.message || '操作失败')
  }
}

onMounted(load)
</script>
