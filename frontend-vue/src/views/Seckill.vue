<template>
  <div>
    <PageHeader title="限时秒杀" subtitle="整点开抢 · 每人限购 · 先到先得" :icon="Zap">
      <router-link to="/orders" class="btn ghost sm"><Package :size="14" />我的订单</router-link>
    </PageHeader>

    <div v-if="loading" class="panel" style="padding: 24px"><span class="spinner" /> 加载中…</div>
    <div v-else-if="!sessions.length" class="empty">暂无秒杀场次，敬请期待</div>
    <div v-else class="sk-list">
      <div v-for="s in sessions" :key="s.session.id" class="panel">
        <div class="sk-head">
          <div>
            <div class="sk-name"><Zap :size="16" />{{ s.session.name }}</div>
            <div class="muted" style="font-size: 12.5px">
              {{ formatTime(s.session.startTime) }} ~ {{ formatTime(s.session.endTime) }}
            </div>
          </div>
          <div class="sk-phase">
            <span class="tag" :class="'ph-' + s.phase">{{ phaseLabel(s.phase) }}</span>
            <div v-if="s.phase === 'ACTIVE'" class="countdown">距结束 <b>{{ countdown(s.session.endTime) }}</b></div>
            <div v-else-if="s.phase === 'UPCOMING'" class="countdown">距开始 <b>{{ countdown(s.session.startTime) }}</b></div>
          </div>
        </div>

        <div class="sk-items">
          <div v-for="it in s.items" :key="it.id" class="sk-item">
            <div class="sk-img">
              <img v-if="it.imageUrl" :src="it.imageUrl" :alt="it.productName" />
              <span v-else>{{ (it.productName || '秒').slice(0, 1) }}</span>
            </div>
            <div class="sk-info">
              <div class="sk-pname">{{ it.productName }}</div>
              <div class="muted" style="font-size: 12px">{{ it.skuName }} · 每人限购 {{ it.limitPerUser }} 件</div>
              <div class="sk-price">
                <span class="now">¥{{ Number(it.seckillPrice).toFixed(2) }}</span>
                <span v-if="it.originalPrice" class="origin">¥{{ Number(it.originalPrice).toFixed(2) }}</span>
              </div>
              <div class="muted" style="font-size: 12px">剩余 {{ it.remaining }} 件</div>
            </div>
            <button class="btn sm" :disabled="s.phase !== 'ACTIVE' || it.remaining <= 0" @click="openGrab(s, it)">
              {{ s.phase === 'UPCOMING' ? '未开始' : it.remaining <= 0 ? '已抢光' : '立即抢购' }}
            </button>
          </div>
        </div>
      </div>
    </div>

    <!-- 抢购确认弹窗 -->
    <div v-if="modal" class="modal-mask" @click.self="closeModal">
      <div class="modal" style="max-width: 420px">
        <div class="form-head">
          <h3>确认抢购</h3>
          <button class="link-btn" @click="closeModal">关闭</button>
        </div>
        <div class="muted" style="font-size: 13px; margin-bottom: 10px">
          {{ modal.item.productName }} · {{ modal.item.skuName }} ·
          <b style="color: #FF5A1F">¥{{ Number(modal.item.seckillPrice).toFixed(2) }}</b>
        </div>
        <div v-if="modal.item.productType === 'PHYSICAL'" class="field">
          <label>收货地址</label>
          <select v-model="modal.addressId" class="input">
            <option :value="null">暂不选择（可在订单中补充）</option>
            <option v-for="a in addresses" :key="a.id" :value="a.id">
              {{ a.receiver }} {{ a.phone }} {{ a.city }}{{ a.district }}{{ a.detail }}
            </option>
          </select>
        </div>
        <div class="field">
          <label>验证码：{{ modal.question || '加载中…' }}</label>
          <input v-model.trim="modal.answer" class="input" placeholder="请输入答案" @keyup.enter="submitGrab" />
        </div>
        <button class="btn" style="width: 100%; margin-top: 8px" :disabled="modal.submitting" @click="submitGrab">
          {{ modal.submitting ? '提交中…' : '确认抢购' }}
        </button>
      </div>
    </div>

    <!-- 排队中 -->
    <div v-if="queuing" class="modal-mask">
      <div class="modal" style="max-width: 300px; text-align: center">
        <span class="spinner" />
        <div style="margin-top: 10px; font-weight: 600">排队中，正在为你创建订单…</div>
        <div class="muted" style="font-size: 12px; margin-top: 6px">请勿关闭页面</div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { Zap, Package } from 'lucide-vue-next'
import PageHeader from '../components/PageHeader.vue'
import { getSeckillSessions, getSeckillPath, getCaptcha, seckillOrder, getSeckillResult, getAddresses } from '../api/mall'
import { toast } from '../utils/toast'

const router = useRouter()
const sessions = ref([])
const addresses = ref([])
const loading = ref(true)
const now = ref(Date.now())
const modal = ref(null)
const queuing = ref(false)
let tick = null

function newRequestId() {
  if (window.crypto?.randomUUID) return window.crypto.randomUUID().replace(/-/g, '')
  return Math.random().toString(36).slice(2) + Date.now().toString(36)
}

function phaseLabel(p) {
  return { ACTIVE: '进行中', UPCOMING: '即将开始', ENDED: '已结束' }[p] || p
}

function formatTime(v) {
  return v ? String(v).replace('T', ' ').slice(0, 16) : '—'
}

function countdown(target) {
  const diff = new Date(target).getTime() - now.value
  if (diff <= 0) return '00:00:00'
  const s = Math.floor(diff / 1000)
  const h = String(Math.floor(s / 3600)).padStart(2, '0')
  const m = String(Math.floor((s % 3600) / 60)).padStart(2, '0')
  const ss = String(s % 60).padStart(2, '0')
  return `${h}:${m}:${ss}`
}

async function loadSessions() {
  try {
    sessions.value = await getSeckillSessions()
  } catch (e) {
    sessions.value = []
  } finally {
    loading.value = false
  }
}

async function openGrab(session, item) {
  if (session.phase !== 'ACTIVE' || item.remaining <= 0) return
  const state = { session, item, captchaId: '', question: '', answer: '', addressId: null, submitting: false }
  modal.value = state
  try {
    const cap = await getCaptcha()
    state.captchaId = cap.captchaId
    state.question = cap.question
  } catch (e) {
    toast('验证码加载失败，请重试', 'error')
  }
}

function closeModal() {
  if (modal.value?.submitting) return
  modal.value = null
}

async function submitGrab() {
  const m = modal.value
  if (!m || m.submitting) return
  if (!m.answer) {
    toast('请输入验证码答案', 'error')
    return
  }
  m.submitting = true
  const requestId = newRequestId()
  try {
    const pathRes = await getSeckillPath(m.session.session.id)
    await seckillOrder(m.session.session.id, pathRes.pathToken, m.item.id, {
      quantity: 1,
      requestId,
      addressId: m.addressId || undefined,
      captchaId: m.captchaId,
      captchaAnswer: m.answer,
    })
    modal.value = null
    queuing.value = true
    await pollResult(requestId)
  } catch (e) {
    m.submitting = false
    toast(e.message || '抢购失败', 'error')
  }
}

async function pollResult(requestId) {
  for (let i = 0; i < 20; i++) {
    await new Promise((r) => setTimeout(r, 800))
    try {
      const res = await getSeckillResult(requestId)
      if (res.status === 'CREATED') {
        queuing.value = false
        toast('抢购成功，请尽快完成支付', 'success')
        router.push(`/orders/${res.orderNo}`)
        return
      }
      if (res.status === 'FAILED') {
        queuing.value = false
        toast(res.message || '抢购失败', 'error')
        loadSessions()
        return
      }
    } catch (e) {
      // 继续轮询
    }
  }
  queuing.value = false
  toast('排队人数较多，请稍后到订单列表查看结果', 'info')
  loadSessions()
}

onMounted(async () => {
  tick = setInterval(() => { now.value = Date.now() }, 1000)
  try { addresses.value = await getAddresses() } catch (e) { addresses.value = [] }
  await loadSessions()
})

onUnmounted(() => {
  if (tick) clearInterval(tick)
})
</script>

<style scoped>
.sk-list { display: flex; flex-direction: column; gap: 14px; }
.sk-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 10px; margin-bottom: 10px; flex-wrap: wrap; }
.sk-name { display: flex; align-items: center; gap: 6px; font-weight: 700; font-size: 16px; }
.sk-name svg { color: #FF5A1F; }
.sk-phase { text-align: right; }
.countdown { font-size: 12.5px; margin-top: 4px; color: var(--muted, #6B7280); }
.countdown b { color: #FF5A1F; font-variant-numeric: tabular-nums; }
.ph-ACTIVE { background: #FFF1EC; color: #FF5A1F; }
.ph-UPCOMING { background: #EEF2FF; color: #4F46E5; }
.ph-ENDED { background: #F3F4F6; color: #6B7280; }
.sk-items { display: grid; grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); gap: 12px; }
.sk-item { display: flex; align-items: center; gap: 10px; border: 1px solid var(--line, #E7EAF0); border-radius: 14px; padding: 10px; }
.sk-img { width: 58px; height: 58px; border-radius: 10px; background: #FFF3EA; display: flex; align-items: center;
  justify-content: center; overflow: hidden; font-weight: 700; color: #FF7A45; flex-shrink: 0; }
.sk-img img { max-width: 100%; max-height: 100%; object-fit: contain; }
.sk-info { flex: 1; min-width: 0; }
.sk-pname { font-weight: 650; font-size: 13.5px; margin-bottom: 2px; }
.sk-price { display: flex; align-items: baseline; gap: 6px; margin: 2px 0; }
.sk-price .now { color: #FF5A1F; font-weight: 800; font-size: 17px; }
.sk-price .origin { color: #9CA3AF; text-decoration: line-through; font-size: 12px; }
.link-btn { border: 0; background: transparent; color: #6B7280; cursor: pointer; font-size: 13px; }
.form-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.form-head h3 { margin: 0; }
</style>
