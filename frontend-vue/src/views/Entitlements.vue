<template>
  <div>
    <PageHeader title="我的权益" subtitle="会员到期时间 · 课程与训练计划" :icon="Crown">
      <router-link to="/mall" class="btn ghost sm"><Store :size="14" />去商城</router-link>
    </PageHeader>

    <div v-if="loading" class="panel" style="padding: 24px"><span class="spinner" /> 加载中…</div>
    <div v-else-if="!list.length" class="empty">还没有虚拟权益，<router-link to="/mall">去商城看看会员与课程</router-link></div>
    <div v-else class="ent-grid">
      <div v-for="e in list" :key="e.id" class="panel ent-card">
        <div class="ent-top">
          <span class="tag" :class="'et-' + e.entitlementType">{{ typeLabel(e.entitlementType) }}</span>
          <span class="tag" :class="e.status === 'ACTIVE' ? 'st-on' : 'st-off'">
            {{ e.status === 'ACTIVE' ? '生效中' : e.status === 'REVOKED' ? '已撤销' : '已过期' }}
          </span>
        </div>
        <div class="ent-title">{{ e.entitlementType === 'MEMBERSHIP' ? 'Fitness Agent 会员' : `商品 #${e.productId}` }}</div>
        <div class="muted" style="font-size: 12.5px">
          {{ e.entitlementType === 'MEMBERSHIP' ? `到期时间：${formatTime(e.expireAt)}` : '买断制 · 长期有效' }}
        </div>
        <div class="muted" style="font-size: 12px; margin-top: 6px">订单号：{{ e.orderNo }}</div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { Crown, Store } from 'lucide-vue-next'
import PageHeader from '../components/PageHeader.vue'
import { getEntitlements } from '../api/mall'

const list = ref([])
const loading = ref(true)

function typeLabel(t) {
  return { MEMBERSHIP: '会员', COURSE: '课程', PLAN: '训练计划' }[t] || t
}

function formatTime(v) {
  return v ? String(v).replace('T', ' ').slice(0, 16) : '—'
}

onMounted(async () => {
  try {
    list.value = await getEntitlements()
  } catch (e) {
    list.value = []
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.ent-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); gap: 12px; }
.ent-card { padding: 14px 16px; }
.ent-top { display: flex; justify-content: space-between; margin-bottom: 10px; }
.ent-title { font-weight: 650; font-size: 15px; margin-bottom: 4px; }
.et-MEMBERSHIP { background: #FFF4E5; color: #B45309; }
.et-COURSE, .et-PLAN { background: #EEF2FF; color: #4F46E5; }
.st-on { background: #ECFDF5; color: #047857; }
.st-off { background: #F3F4F6; color: #6B7280; }
</style>
