<template>
  <div class="page-card">
    <div class="toolbar">
      <el-select v-model="filter.status" clearable placeholder="全部状态" style="width: 150px" @change="load">
        <el-option v-for="(label, value) in STATUS" :key="value" :label="label" :value="value" />
      </el-select>
      <el-input v-model.trim="filter.keyword" clearable placeholder="订单号" style="width: 220px" @keyup.enter="load" />
      <el-button @click="load">查询</el-button>
    </div>

    <el-table :data="list" v-loading="loading" stripe>
      <el-table-column prop="orderNo" label="订单号" width="210" />
      <el-table-column prop="userId" label="用户ID" width="80" />
      <el-table-column label="类型" width="90">
        <template #default="{ row }">{{ row.orderType === 'SECKILL' ? '秒杀' : '普通' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag size="small" :type="statusType(row.status)">{{ STATUS[row.status] || row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="实付" width="100">
        <template #default="{ row }">¥{{ Number(row.payAmount).toFixed(2) }}</template>
      </el-table-column>
      <el-table-column prop="payChannel" label="支付渠道" width="90" />
      <el-table-column prop="createdAt" label="下单时间" min-width="160" />
      <el-table-column label="操作" width="90">
        <template #default="{ row }">
          <el-button size="small" @click="openDetail(row.orderNo)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-drawer v-model="drawer" :title="`订单详情 ${detail?.order?.orderNo || ''}`" size="640px">
      <div v-if="detail" v-loading="detailLoading">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="状态">
            <el-tag size="small" :type="statusType(detail.order.status)">{{ STATUS[detail.order.status] || detail.order.status }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="类型">{{ detail.order.orderType === 'SECKILL' ? '秒杀订单' : '普通订单' }}</el-descriptions-item>
          <el-descriptions-item label="商品总额">¥{{ Number(detail.order.goodsAmount).toFixed(2) }}</el-descriptions-item>
          <el-descriptions-item label="实付">¥{{ Number(detail.order.payAmount).toFixed(2) }}</el-descriptions-item>
          <el-descriptions-item label="运费">¥{{ Number(detail.order.freightAmount).toFixed(2) }}</el-descriptions-item>
          <el-descriptions-item label="优惠">-¥{{ Number(detail.order.discountAmount).toFixed(2) }}</el-descriptions-item>
          <el-descriptions-item label="备注" :span="2">{{ detail.order.remark || '—' }}</el-descriptions-item>
          <el-descriptions-item label="收货快照" :span="2">
            <span v-if="detail.order.addressSnapshot">{{ detail.order.addressSnapshot }}</span>
            <span v-else>—</span>
          </el-descriptions-item>
        </el-descriptions>

        <h4 style="margin: 16px 0 8px">子订单（履约）</h4>
        <el-card v-for="sub in detail.subOrders" :key="sub.id" shadow="never" style="margin-bottom: 10px">
          <div style="display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 8px">
            <div>
              <b>{{ sub.subType === 'PHYSICAL' ? '实物' : '虚拟' }}</b>
              <span class="muted" style="margin-left: 8px">{{ sub.subOrderNo }}</span>
              <el-tag size="small" style="margin-left: 8px">{{ sub.status }}</el-tag>
              <span class="muted" style="margin-left: 8px">¥{{ Number(sub.amount).toFixed(2) }}</span>
              <span v-if="sub.trackingNo" class="muted" style="margin-left: 8px">运单 {{ sub.trackingNo }}</span>
            </div>
            <div v-if="sub.subType === 'PHYSICAL' && sub.status === 'WAIT_SHIP'" style="display: flex; gap: 6px">
              <el-input v-model.trim="tracking[sub.subOrderNo]" size="small" placeholder="运单号" style="width: 140px" />
              <el-button size="small" type="primary" @click="ship(sub)">发货</el-button>
            </div>
          </div>
          <el-table :data="itemsOf(sub.id)" size="small" style="margin-top: 8px">
            <el-table-column prop="productName" label="商品" />
            <el-table-column prop="skuName" label="规格" />
            <el-table-column prop="price" label="单价" width="90" />
            <el-table-column prop="quantity" label="数量" width="70" />
          </el-table>
        </el-card>

        <template v-if="detail.refunds?.length">
          <h4 style="margin: 16px 0 8px">退款记录</h4>
          <el-table :data="detail.refunds" size="small">
            <el-table-column prop="refundNo" label="退款单号" width="190" />
            <el-table-column prop="amount" label="金额" width="90" />
            <el-table-column prop="reason" label="原因" />
            <el-table-column prop="status" label="状态" width="100" />
          </el-table>
        </template>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { listOrders, getOrder, shipOrder } from '../api/admin'

const STATUS = {
  WAIT_PAY: '待支付', PAID: '已支付', COMPLETED: '已完成', CANCELLED: '已取消', REFUNDED: '已退款',
}
const filter = ref({ status: '', keyword: '' })
const list = ref([])
const loading = ref(false)
const drawer = ref(false)
const detail = ref(null)
const detailLoading = ref(false)
const tracking = ref({})

function statusType(s) {
  return { WAIT_PAY: 'warning', PAID: 'primary', COMPLETED: 'success', CANCELLED: 'info', REFUNDED: 'danger' }[s] || 'info'
}
function itemsOf(subId) {
  return (detail.value?.items || []).filter((i) => i.subOrderId === subId)
}

async function load() {
  loading.value = true
  try {
    const data = await listOrders({
      status: filter.value.status || undefined, keyword: filter.value.keyword || undefined, page: 1, size: 50,
    })
    list.value = data.list || []
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    loading.value = false
  }
}

async function openDetail(orderNo) {
  drawer.value = true
  detailLoading.value = true
  try {
    detail.value = await getOrder(orderNo)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    detailLoading.value = false
  }
}

async function ship(sub) {
  const no = tracking.value[sub.subOrderNo]
  if (!no) return ElMessage.warning('请填写运单号')
  try {
    await shipOrder(sub.subOrderNo, no)
    ElMessage.success('发货成功')
    detail.value = await getOrder(detail.value.order.orderNo)
    load()
  } catch (e) {
    ElMessage.error(e.message)
  }
}

onMounted(load)
</script>
