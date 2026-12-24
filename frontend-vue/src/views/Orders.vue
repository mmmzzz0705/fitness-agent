<template>
  <div>
    <PageHeader title="我的订单" :subtitle="`共 ${total} 笔订单`" :icon="Package">
      <router-link to="/entitlements" class="btn ghost sm"><Crown :size="14" />我的权益</router-link>
      <router-link to="/mall" class="btn ghost sm"><Store :size="14" />继续逛逛</router-link>
    </PageHeader>

    <div class="seg" style="margin-bottom: 14px; flex-wrap: wrap">
      <button v-for="s in STATUS_TABS" :key="s.value" :class="{ on: status === s.value }"
              @click="switchStatus(s.value)">{{ s.label }}</button>
    </div>

    <div v-if="loading" class="panel" style="padding: 24px"><span class="spinner" /> 加载中…</div>
    <div v-else-if="!orders.length" class="empty">暂无订单，<router-link to="/mall">去商城看看</router-link></div>
    <div v-else class="order-list">
      <div v-for="o in orders" :key="o.orderNo" class="panel order-card" @click="goDetail(o.orderNo)">
        <div class="oc-head">
          <span class="oc-no">{{ o.orderNo }}</span>
          <span class="tag" :class="'st-' + o.status">{{ statusLabel(o.status) }}</span>
        </div>
        <div class="oc-body">
          <div>
            <div class="oc-meta muted">下单时间：{{ formatTime(o.createdAt) }}</div>
            <div class="oc-meta muted">
              {{ o.orderType === 'SECKILL' ? '秒杀订单' : '普通订单' }}
              <template v-if="o.status === 'WAIT_PAY'"> · 请在 {{ formatTime(o.expireTime) }} 前支付</template>
            </div>
          </div>
          <div class="oc-amount">
            <span class="muted" style="font-size: 12px">实付</span>
            <b>¥{{ Number(o.payAmount).toFixed(2) }}</b>
          </div>
        </div>
        <div class="oc-foot">
          <button v-if="o.status === 'WAIT_PAY'" class="btn ghost sm" @click.stop="onCancel(o)">取消订单</button>
          <button class="btn sm" @click.stop="goDetail(o.orderNo)">
            {{ o.status === 'WAIT_PAY' ? '去支付' : '查看详情' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { Package, Crown, Store } from 'lucide-vue-next'
import PageHeader from '../components/PageHeader.vue'
import { getOrders, cancelOrder } from '../api/mall'
import { toast } from '../utils/toast'

const router = useRouter()
const STATUS_TABS = [
  { value: '', label: '全部' },
  { value: 'WAIT_PAY', label: '待支付' },
  { value: 'PAID', label: '已支付' },
  { value: 'COMPLETED', label: '已完成' },
  { value: 'CANCELLED', label: '已取消' },
  { value: 'REFUNDED', label: '已退款' },
]
const STATUS_LABEL = {
  WAIT_PAY: '待支付', PAID: '已支付', COMPLETED: '已完成', CANCELLED: '已取消', REFUNDED: '已退款',
}

const orders = ref([])
const total = ref(0)
const status = ref('')
const loading = ref(true)

function statusLabel(s) {
  return STATUS_LABEL[s] || s
}

function formatTime(v) {
  if (!v) return '—'
  return String(v).replace('T', ' ').slice(0, 16)
}

async function load() {
  loading.value = true
  try {
    const data = await getOrders({ status: status.value || undefined, page: 1, size: 50 })
    orders.value = data.list || []
    total.value = data.total || 0
  } catch (e) {
    orders.value = []
  } finally {
    loading.value = false
  }
}

function switchStatus(v) {
  status.value = v
  load()
}

function goDetail(orderNo) {
  router.push(`/orders/${orderNo}`)
}

async function onCancel(o) {
  try {
    await cancelOrder(o.orderNo)
    toast('订单已取消', 'success')
    load()
  } catch (e) {
    toast(e.message || '取消失败', 'error')
  }
}

onMounted(load)
</script>

<style scoped>
.order-list { display: flex; flex-direction: column; gap: 12px; }
.order-card { cursor: pointer; transition: .15s; }
.order-card:hover { box-shadow: 0 10px 24px -16px rgba(16, 24, 40, .3); }
.oc-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.oc-no { font-family: ui-monospace, monospace; font-size: 12.5px; color: var(--muted, #6B7280); }
.oc-body { display: flex; justify-content: space-between; align-items: center; gap: 10px; }
.oc-meta { font-size: 12.5px; margin-top: 2px; }
.oc-amount b { color: #FF5A1F; font-size: 19px; margin-left: 4px; }
.oc-foot { display: flex; justify-content: flex-end; gap: 8px; margin-top: 10px; padding-top: 10px; border-top: 1px dashed var(--line, #EEF1F5); }
.st-WAIT_PAY { background: #FFF4E5; color: #B45309; }
.st-PAID { background: #EEF2FF; color: #4F46E5; }
.st-COMPLETED { background: #ECFDF5; color: #047857; }
.st-CANCELLED { background: #F3F4F6; color: #6B7280; }
.st-REFUNDED { background: #FEF2F2; color: #B91C1C; }
</style>
