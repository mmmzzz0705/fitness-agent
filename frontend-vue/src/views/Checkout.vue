<template>
  <div>
    <PageHeader title="确认订单" subtitle="核对商品、地址与优惠" :icon="ClipboardCheck">
      <router-link to="/cart" class="btn ghost sm">返回购物车</router-link>
    </PageHeader>

    <div v-if="loading" class="panel" style="padding: 24px"><span class="spinner" /> 加载中…</div>
    <template v-else>
      <!-- 商品清单 -->
      <div class="panel" style="margin-bottom: 14px">
        <h3>商品清单</h3>
        <div v-for="it in preview.items" :key="it.skuId" class="co-row">
          <div class="co-img">
            <img v-if="it.imageUrl" :src="it.imageUrl" :alt="it.productName" />
            <span v-else>{{ (it.productName || '商').slice(0, 1) }}</span>
          </div>
          <div class="co-info">
            <div class="co-name">{{ it.productName }}</div>
            <div class="muted" style="font-size: 12px">{{ it.skuName }}
              <span class="tag" style="margin-left: 6px">{{ it.productType === 'VIRTUAL' ? '虚拟' : '实物' }}</span>
            </div>
          </div>
          <div class="muted">¥{{ Number(it.price).toFixed(2) }} × {{ it.quantity }}</div>
          <div class="co-sub">¥{{ Number(it.subtotal).toFixed(2) }}</div>
        </div>
      </div>

      <!-- 收货地址 -->
      <div v-if="hasPhysical" class="panel" style="margin-bottom: 14px">
        <h3>收货地址</h3>
        <div v-if="addresses.length" class="addr-list">
          <div v-for="a in addresses" :key="a.id" class="addr-card" :class="{ on: addressId === a.id }"
               @click="addressId = a.id">
            <div class="addr-top">
              <b>{{ a.receiver }}</b> <span class="muted">{{ a.phone }}</span>
              <span v-if="a.isDefault === 1" class="tag" style="margin-left: 6px">默认</span>
            </div>
            <div class="addr-detail">{{ a.province }} {{ a.city }} {{ a.district }} {{ a.detail }}</div>
            <button class="link-btn" @click.stop="removeAddress(a)">删除</button>
          </div>
        </div>
        <div v-else class="muted" style="font-size: 13px; margin-bottom: 8px">暂无收货地址，请先新增</div>
        <button class="btn ghost sm" @click="showAddrForm = !showAddrForm">
          {{ showAddrForm ? '收起' : '+ 新增地址' }}
        </button>
        <div v-if="showAddrForm" class="addr-form">
          <input v-model.trim="addrForm.receiver" class="input" placeholder="收货人" />
          <input v-model.trim="addrForm.phone" class="input" placeholder="手机号" maxlength="11" />
          <input v-model.trim="addrForm.province" class="input" placeholder="省" />
          <input v-model.trim="addrForm.city" class="input" placeholder="市" />
          <input v-model.trim="addrForm.district" class="input" placeholder="区" />
          <input v-model.trim="addrForm.detail" class="input" style="grid-column: span 2" placeholder="详细地址" />
          <button class="btn sm" @click="saveAddress">保存地址</button>
        </div>
      </div>

      <!-- 优惠券 -->
      <div class="panel" style="margin-bottom: 14px">
        <h3>优惠券</h3>
        <div v-if="!preview.availableCoupons?.length" class="muted" style="font-size: 13px">当前没有可用优惠券</div>
        <div v-else class="chips">
          <button class="chip" :class="{ on: couponId === null }" @click="selectCoupon(null)">不使用</button>
          <button v-for="c in preview.availableCoupons" :key="c.id" class="chip" :class="{ on: couponId === c.id }"
                  @click="selectCoupon(c.id)">{{ c.name }}（-¥{{ Number(c.discount).toFixed(2) }}）</button>
        </div>
        <div class="field" style="margin-top: 12px">
          <label>订单备注</label>
          <input v-model.trim="remark" class="input" maxlength="200" placeholder="选填，如：请尽快发货" />
        </div>
      </div>

      <!-- 金额与提交 -->
      <div class="panel">
        <div class="sum-line"><span>商品总额</span><span>¥{{ Number(preview.goodsAmount).toFixed(2) }}</span></div>
        <div class="sum-line"><span>运费</span><span>{{ Number(preview.freightAmount) === 0 ? '包邮' : '¥' + Number(preview.freightAmount).toFixed(2) }}</span></div>
        <div class="sum-line"><span>优惠</span><span style="color: #FF5A1F">-¥{{ Number(preview.discountAmount).toFixed(2) }}</span></div>
        <div class="sum-line total"><span>实付</span><span>¥{{ Number(preview.payAmount).toFixed(2) }}</span></div>
        <button class="btn" style="width: 100%; margin-top: 12px" :disabled="submitting" @click="submit">
          {{ submitting ? '提交中…' : '提交订单' }}
        </button>
      </div>
    </template>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ClipboardCheck } from 'lucide-vue-next'
import PageHeader from '../components/PageHeader.vue'
import {
  getAddresses, createAddress, deleteAddress, getCart, deleteCartItem,
  previewOrder, createOrder,
} from '../api/mall'
import { toast } from '../utils/toast'

const route = useRoute()
const router = useRouter()

const loading = ref(true)
const submitting = ref(false)
const addresses = ref([])
const addressId = ref(null)
const showAddrForm = ref(false)
const addrForm = ref({ receiver: '', phone: '', province: '', city: '', district: '', detail: '' })
const couponId = ref(null)
const remark = ref('')
const preview = ref({ items: [], availableCoupons: [], goodsAmount: 0, freightAmount: 0, discountAmount: 0, payAmount: 0 })
const orderItems = ref([])
const fromCart = ref(false)
const cartItemIds = ref([])

const hasPhysical = computed(() => preview.value.items.some((i) => i.productType === 'PHYSICAL'))

function newRequestId() {
  if (window.crypto?.randomUUID) return window.crypto.randomUUID().replace(/-/g, '')
  return Math.random().toString(36).slice(2) + Date.now().toString(36)
}

async function loadPreview() {
  try {
    const data = await previewOrder({
      items: orderItems.value,
      couponId: couponId.value || undefined,
    })
    preview.value = data
  } catch (e) {
    toast(e.message || '结算试算失败', 'error')
  }
}

async function selectCoupon(id) {
  couponId.value = id
  await loadPreview()
}

async function loadAddresses() {
  try {
    addresses.value = await getAddresses()
    const def = addresses.value.find((a) => a.isDefault === 1) || addresses.value[0]
    if (!addressId.value && def) addressId.value = def.id
  } catch (e) {
    addresses.value = []
  }
}

async function saveAddress() {
  const f = addrForm.value
  if (!f.receiver || !f.phone || !f.province || !f.city || !f.district || !f.detail) {
    toast('请完整填写收货地址', 'error')
    return
  }
  try {
    const created = await createAddress({ ...f, isDefault: addresses.value.length === 0 ? 1 : 0 })
    await loadAddresses()
    addressId.value = created.id
    showAddrForm.value = false
    addrForm.value = { receiver: '', phone: '', province: '', city: '', district: '', detail: '' }
    toast('地址已保存', 'success')
  } catch (e) {
    toast(e.message || '保存失败', 'error')
  }
}

async function removeAddress(a) {
  try {
    await deleteAddress(a.id)
    await loadAddresses()
    if (addressId.value === a.id) addressId.value = addresses.value[0]?.id || null
  } catch (e) {
    toast(e.message || '删除失败', 'error')
  }
}

async function submit() {
  if (hasPhysical.value && !addressId.value) {
    toast('请选择收货地址', 'error')
    return
  }
  submitting.value = true
  try {
    const order = await createOrder({
      items: orderItems.value,
      addressId: hasPhysical.value ? addressId.value : (addressId.value || undefined),
      couponId: couponId.value || undefined,
      remark: remark.value || undefined,
      requestId: newRequestId(),
    })
    if (fromCart.value) {
      for (const id of cartItemIds.value) {
        try { await deleteCartItem(id) } catch (e) { /* 忽略清理失败 */ }
      }
    }
    toast('下单成功，请完成支付', 'success')
    router.replace(`/orders/${order.order.orderNo}`)
  } catch (e) {
    toast(e.message || '下单失败', 'error')
  } finally {
    submitting.value = false
  }
}

onMounted(async () => {
  try {
    if (route.query.items) {
      orderItems.value = String(route.query.items).split(',').map((pair) => {
        const [skuId, quantity] = pair.split(':')
        return { skuId: Number(skuId), quantity: Number(quantity || 1) }
      })
    } else {
      const cart = await getCart()
      const checked = cart.filter((i) => i.checked === 1 && i.valid)
      fromCart.value = true
      cartItemIds.value = checked.map((i) => i.id)
      orderItems.value = checked.map((i) => ({ skuId: i.skuId, quantity: i.quantity }))
    }
    if (!orderItems.value.length) {
      toast('没有可结算的商品', 'error')
      router.replace('/cart')
      return
    }
    await loadAddresses()
    await loadPreview()
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.co-row { display: flex; align-items: center; gap: 12px; padding: 10px 0; border-bottom: 1px solid var(--line, #EEF1F5); }
.co-row:last-child { border-bottom: 0; }
.co-img { width: 46px; height: 46px; border-radius: 10px; background: #FFF3EA; display: flex; align-items: center;
  justify-content: center; overflow: hidden; font-weight: 700; color: #FF7A45; }
.co-img img { max-width: 100%; max-height: 100%; object-fit: contain; }
.co-info { flex: 1; min-width: 0; }
.co-name { font-weight: 600; font-size: 13.5px; }
.co-sub { width: 90px; text-align: right; font-weight: 650; color: #FF5A1F; }
.addr-list { display: grid; grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); gap: 10px; margin-bottom: 10px; }
.addr-card { position: relative; border: 1.5px solid var(--line, #E7EAF0); border-radius: 12px; padding: 10px 12px; cursor: pointer; }
.addr-card.on { border-color: #FF5A1F; background: #FFF7F2; }
.addr-top { font-size: 13.5px; margin-bottom: 4px; }
.addr-detail { font-size: 12.5px; color: var(--muted, #6B7280); padding-right: 36px; }
.link-btn { position: absolute; right: 10px; bottom: 8px; border: 0; background: transparent; color: #9CA3AF; font-size: 12px; cursor: pointer; }
.link-btn:hover { color: #EF4444; }
.addr-form { display: grid; grid-template-columns: repeat(2, 1fr); gap: 8px; margin-top: 10px; }
.sum-line { display: flex; justify-content: space-between; padding: 6px 0; font-size: 13.5px; color: var(--muted, #4B5563); }
.sum-line.total { border-top: 1px dashed var(--line, #E7EAF0); margin-top: 6px; padding-top: 10px; font-weight: 700; color: var(--ink, #111827); font-size: 15px; }
.sum-line.total span:last-child { color: #FF5A1F; font-size: 22px; }
</style>
