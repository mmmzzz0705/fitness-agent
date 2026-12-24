<template>
  <div>
    <PageHeader :title="`订单 ${orderNo}`" :subtitle="order ? statusLabel(order.status) : ''" :icon="Package">
      <router-link to="/orders" class="btn ghost sm">返回订单列表</router-link>
    </PageHeader>

    <div v-if="loading" class="panel" style="padding: 24px"><span class="spinner" /> 加载中…</div>
    <div v-else-if="!detail" class="empty">订单不存在</div>
    <template v-else>
      <!-- 状态与支付 -->
      <div class="panel" style="margin-bottom: 14px">
        <div class="od-head">
          <div>
            <span class="tag" :class="'st-' + detail.order.status">{{ statusLabel(detail.order.status) }}</span>
            <span class="muted" style="margin-left: 8px; font-size: 12.5px">
              {{ detail.order.orderType === 'SECKILL' ? '秒杀订单' : '普通订单' }} · 下单于 {{ formatTime(detail.order.createdAt) }}
            </span>
          </div>
          <div class="od-amount">实付 <b>¥{{ Number(detail.order.payAmount).toFixed(2) }}</b></div>
        </div>
        <div class="sum-line"><span>商品总额</span><span>¥{{ Number(detail.order.goodsAmount).toFixed(2) }}</span></div>
        <div class="sum-line"><span>运费</span><span>{{ Number(detail.order.freightAmount) === 0 ? '包邮' : '¥' + Number(detail.order.freightAmount).toFixed(2) }}</span></div>
        <div class="sum-line"><span>优惠</span><span>-¥{{ Number(detail.order.discountAmount).toFixed(2) }}</span></div>
        <div v-if="detail.order.remark" class="sum-line"><span>备注</span><span>{{ detail.order.remark }}</span></div>

        <div v-if="detail.order.status === 'WAIT_PAY'" class="pay-box">
          <div class="muted" style="font-size: 12.5px; margin-bottom: 8px">
            请在 {{ formatTime(detail.order.expireTime) }} 前完成支付，超时订单将自动关闭
          </div>
          <div class="chips" style="margin-bottom: 10px">
            <button class="chip" :class="{ on: channel === 'MOCK' }" @click="channel = 'MOCK'">模拟支付（本地）</button>
            <button class="chip" :class="{ on: channel === 'WECHAT' }" @click="channel = 'WECHAT'">微信支付</button>
          </div>
          <div class="row" style="gap: 8px; flex-wrap: wrap">
            <button class="btn" :disabled="paying" @click="onPay">{{ paying ? '处理中…' : '立即支付' }}</button>
            <button class="btn ghost" @click="onCancel">取消订单</button>
          </div>
          <div v-if="codeUrl" class="code-url">
            微信 Native 支付链接：<code>{{ codeUrl }}</code>
            <div style="margin-top: 8px">
              <button class="btn ghost sm" @click="onSync">我已完成支付，刷新状态</button>
            </div>
          </div>
        </div>
      </div>

      <!-- 子订单 -->
      <div v-for="sub in detail.subOrders" :key="sub.id" class="panel" style="margin-bottom: 14px">
        <div class="sub-head">
          <div>
            <b>{{ sub.subType === 'PHYSICAL' ? '实物履约' : '虚拟权益' }}</b>
            <span class="muted" style="font-size: 12px; margin-left: 8px">{{ sub.subOrderNo }}</span>
          </div>
          <span class="tag" :class="'sst-' + sub.status">{{ subStatusLabel(sub.status) }}</span>
        </div>
        <div v-for="it in itemsOf(sub.id)" :key="it.id" class="co-row">
          <div class="co-img">
            <img v-if="it.imageUrl" :src="it.imageUrl" :alt="it.productName" />
            <span v-else>{{ (it.productName || '商').slice(0, 1) }}</span>
          </div>
          <div class="co-info">
            <div class="co-name">{{ it.productName }}</div>
            <div class="muted" style="font-size: 12px">{{ it.skuName }}</div>
          </div>
          <div class="muted">¥{{ Number(it.price).toFixed(2) }} × {{ it.quantity }}</div>
          <div class="co-sub">¥{{ Number(it.subtotal).toFixed(2) }}</div>
        </div>
        <div class="sub-foot">
          <span class="muted" style="font-size: 12.5px">
            子单金额 ¥{{ Number(sub.amount).toFixed(2) }}
            <template v-if="sub.freightAmount > 0">（含运费 ¥{{ Number(sub.freightAmount).toFixed(2) }}）</template>
            <template v-if="sub.trackingNo"> · 运单号 {{ sub.trackingNo }}</template>
          </span>
          <div class="row" style="gap: 8px; flex-wrap: wrap">
            <template v-if="sub.subType === 'PHYSICAL' && sub.status === 'SHIPPED'">
              <button class="btn sm" @click="onConfirm(sub)">确认收货</button>
            </template>
            <template v-if="canRefund(sub)">
              <input v-if="refundTarget === sub.subOrderNo" v-model.trim="refundReason" class="input"
                     style="width: 170px" placeholder="退款原因" maxlength="200" />
              <button v-if="refundTarget !== sub.subOrderNo" class="btn ghost sm" @click="startRefund(sub)">申请退款</button>
              <template v-else>
                <button class="btn sm" @click="submitRefund(sub)">提交</button>
                <button class="btn ghost sm" @click="refundTarget = null">取消</button>
              </template>
            </template>
            <span v-if="sub.subType === 'VIRTUAL' && sub.status === 'WAIT_FULFILL'" class="muted" style="font-size: 12.5px">
              <span class="spinner" /> 权益发放中…
            </span>
            <router-link v-if="sub.subType === 'VIRTUAL' && sub.status === 'FULFILLED'" to="/entitlements"
                         class="btn ghost sm">查看我的权益</router-link>
          </div>
        </div>
      </div>

      <!-- 退款记录 -->
      <div v-if="detail.refunds?.length" class="panel">
        <h3>退款记录</h3>
        <div v-for="r in detail.refunds" :key="r.id" class="refund-row">
          <div>
            <div><b>¥{{ Number(r.amount).toFixed(2) }}</b> · {{ r.reason }}</div>
            <div class="muted" style="font-size: 12px">{{ r.refundNo }} · {{ formatTime(r.createdAt) }}
              <template v-if="r.rejectReason"> · 驳回原因：{{ r.rejectReason }}</template>
            </div>
          </div>
          <span class="tag">{{ refundLabel(r.status) }}</span>
        </div>
      </div>
    </template>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRoute } from 'vue-router'
import { Package } from 'lucide-vue-next'
import PageHeader from '../components/PageHeader.vue'
import {
  getOrder, payOrder, mockPay, syncPayment, cancelOrder, confirmReceive, applyRefund,
} from '../api/mall'
import { toast } from '../utils/toast'

const route = useRoute()
const orderNo = computed(() => route.params.orderNo)
const loading = ref(true)
const detail = ref(null)
const paying = ref(false)
const channel = ref('MOCK')
const codeUrl = ref('')
const refundTarget = ref(null)
const refundReason = ref('')
let pollTimer = null
let pollCount = 0

const ORDER_LABEL = {
  WAIT_PAY: '待支付', PAID: '已支付', COMPLETED: '已完成', CANCELLED: '已取消', REFUNDED: '已退款',
}
const SUB_LABEL = {
  WAIT_SHIP: '待发货', SHIPPED: '已发货', COMPLETED: '已完成', WAIT_FULFILL: '发放中',
  FULFILLED: '已发放', REFUNDING: '退款中', REFUNDED: '已退款', CANCELLED: '已取消',
}
const REFUND_LABEL = {
  APPLIED: '待审核', APPROVED: '已通过', REJECTED: '已驳回', REFUNDING: '退款中', SUCCESS: '已退款', FAILED: '失败',
}

function statusLabel(s) { return ORDER_LABEL[s] || s }
function subStatusLabel(s) { return SUB_LABEL[s] || s }
function refundLabel(s) { return REFUND_LABEL[s] || s }
function formatTime(v) { return v ? String(v).replace('T', ' ').slice(0, 16) : '—' }
function itemsOf(subId) { return (detail.value?.items || []).filter((i) => i.subOrderId === subId) }
function canRefund(sub) {
  return (sub.subType === 'PHYSICAL' && sub.status === 'WAIT_SHIP')
    || (sub.subType === 'VIRTUAL' && sub.status === 'WAIT_FULFILL')
}

async function load() {
  try {
    detail.value = await getOrder(orderNo.value)
  } catch (e) {
    detail.value = null
  } finally {
    loading.value = false
  }
  schedulePollIfNeeded()
}

function schedulePollIfNeeded() {
  const waiting = detail.value?.subOrders?.some((s) => s.status === 'WAIT_FULFILL')
  if (waiting && !pollTimer && pollCount < 12) {
    pollTimer = setInterval(async () => {
      pollCount++
      await load()
      if (pollCount >= 12) stopPoll()
    }, 1500)
  } else if (!waiting) {
    stopPoll()
  }
}

function stopPoll() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

async function onPay() {
  paying.value = true
  try {
    const res = await payOrder(orderNo.value, channel.value)
    if (res.mock) {
      await mockPay(res.payNo)
      toast('支付成功', 'success')
      await load()
    } else {
      codeUrl.value = res.codeUrl || ''
      toast('请使用微信扫码支付', 'info')
    }
  } catch (e) {
    toast(e.message || '发起支付失败', 'error')
  } finally {
    paying.value = false
  }
}

async function onSync() {
  try {
    const res = await payOrder(orderNo.value, 'WECHAT')
    const st = await syncPayment(res.payNo)
    if (st.status === 'SUCCESS') {
      toast('支付成功', 'success')
      codeUrl.value = ''
      await load()
    } else {
      toast('尚未检测到支付结果，请稍后再试', 'info')
    }
  } catch (e) {
    toast(e.message || '查询失败', 'error')
  }
}

async function onCancel() {
  try {
    await cancelOrder(orderNo.value)
    toast('订单已取消', 'success')
    await load()
  } catch (e) {
    toast(e.message || '取消失败', 'error')
  }
}

async function onConfirm(sub) {
  try {
    await confirmReceive(sub.subOrderNo)
    toast('已确认收货', 'success')
    await load()
  } catch (e) {
    toast(e.message || '操作失败', 'error')
  }
}

function startRefund(sub) {
  refundTarget.value = sub.subOrderNo
  refundReason.value = ''
}

async function submitRefund(sub) {
  if (!refundReason.value) {
    toast('请填写退款原因', 'error')
    return
  }
  try {
    await applyRefund(sub.subOrderNo, refundReason.value)
    toast('退款申请已提交，等待管理员审核', 'success')
    refundTarget.value = null
    await load()
  } catch (e) {
    toast(e.message || '申请失败', 'error')
  }
}

onMounted(load)
onUnmounted(stopPoll)
</script>

<style scoped>
.od-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; flex-wrap: wrap; gap: 8px; }
.od-amount b { color: #FF5A1F; font-size: 22px; }
.sum-line { display: flex; justify-content: space-between; padding: 4px 0; font-size: 13px; color: var(--muted, #4B5563); }
.pay-box { margin-top: 12px; padding: 12px; border-radius: 12px; background: #FFF7F2; }
.code-url { margin-top: 10px; font-size: 12.5px; word-break: break-all; }
.sub-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.co-row { display: flex; align-items: center; gap: 12px; padding: 8px 0; border-bottom: 1px solid var(--line, #EEF1F5); }
.co-row:last-of-type { border-bottom: 0; }
.co-img { width: 42px; height: 42px; border-radius: 10px; background: #FFF3EA; display: flex; align-items: center;
  justify-content: center; overflow: hidden; font-weight: 700; color: #FF7A45; }
.co-img img { max-width: 100%; max-height: 100%; object-fit: contain; }
.co-info { flex: 1; min-width: 0; }
.co-name { font-weight: 600; font-size: 13.5px; }
.co-sub { width: 84px; text-align: right; font-weight: 650; color: #FF5A1F; }
.sub-foot { display: flex; justify-content: space-between; align-items: center; gap: 10px; margin-top: 8px; padding-top: 8px;
  border-top: 1px dashed var(--line, #EEF1F5); flex-wrap: wrap; }
.refund-row { display: flex; justify-content: space-between; align-items: center; padding: 8px 0; border-bottom: 1px solid var(--line, #EEF1F5); }
.refund-row:last-child { border-bottom: 0; }
.st-WAIT_PAY { background: #FFF4E5; color: #B45309; }
.st-PAID { background: #EEF2FF; color: #4F46E5; }
.st-COMPLETED { background: #ECFDF5; color: #047857; }
.st-CANCELLED { background: #F3F4F6; color: #6B7280; }
.st-REFUNDED { background: #FEF2F2; color: #B91C1C; }
.sst-WAIT_SHIP { background: #FFF4E5; color: #B45309; }
.sst-SHIPPED { background: #E0F2FE; color: #0369A1; }
.sst-WAIT_FULFILL { background: #FFF4E5; color: #B45309; }
.sst-FULFILLED, .sst-COMPLETED { background: #ECFDF5; color: #047857; }
.sst-REFUNDING { background: #FEF3C7; color: #92400E; }
.sst-REFUNDED, .sst-CANCELLED { background: #F3F4F6; color: #6B7280; }
</style>
