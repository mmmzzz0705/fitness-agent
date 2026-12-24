<template>
  <div>
    <PageHeader title="购物车" :subtitle="`共 ${items.length} 件商品`" :icon="ShoppingCart">
      <button v-if="items.length" class="btn ghost sm" @click="onClear">清空</button>
    </PageHeader>

    <div v-if="loading" class="panel" style="padding: 24px"><span class="spinner" /> 加载中…</div>
    <div v-else-if="!items.length" class="empty">
      购物车还是空的，<router-link to="/mall">去商城逛逛</router-link>
    </div>
    <template v-else>
      <div class="panel" style="padding: 6px 16px">
        <div v-for="it in items" :key="it.id" class="cart-row" :class="{ invalid: !it.valid }">
          <input type="checkbox" :checked="it.checked === 1" :disabled="!it.valid"
                 @change="toggle(it, $event.target.checked)" />
          <div class="cr-img">
            <img v-if="it.imageUrl" :src="it.imageUrl" :alt="it.productName" />
            <span v-else>{{ (it.productName || '商').slice(0, 1) }}</span>
          </div>
          <div class="cr-info">
            <div class="cr-name">{{ it.productName }}</div>
            <div class="cr-sku muted">{{ it.skuName }}
              <span v-if="!it.valid" class="tag" style="margin-left: 6px">已失效</span>
            </div>
          </div>
          <div class="cr-price">¥{{ Number(it.price).toFixed(2) }}</div>
          <div class="stepper">
            <button :disabled="it.quantity <= 1 || !it.valid" @click="changeQty(it, it.quantity - 1)"><Minus :size="13" /></button>
            <span>{{ it.quantity }}</span>
            <button :disabled="it.quantity >= 99 || !it.valid" @click="changeQty(it, it.quantity + 1)"><Plus :size="13" /></button>
          </div>
          <div class="cr-sub">¥{{ Number(it.subtotal).toFixed(2) }}</div>
          <button class="icon-btn" title="删除" @click="remove(it)"><Trash2 :size="15" /></button>
        </div>
      </div>

      <div class="panel cart-foot">
        <label class="row" style="gap: 6px; align-items: center">
          <input type="checkbox" :checked="allChecked" @change="toggleAll($event.target.checked)" /> 全选
        </label>
        <div class="grow" />
        <div class="cf-total">合计：<b>¥{{ total.toFixed(2) }}</b></div>
        <button class="btn" :disabled="!checkedItems.length" @click="goCheckout">
          去结算（{{ checkedItems.length }}）
        </button>
      </div>
    </template>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ShoppingCart, Minus, Plus, Trash2 } from 'lucide-vue-next'
import PageHeader from '../components/PageHeader.vue'
import { getCart, updateCartItem, deleteCartItem, clearCart } from '../api/mall'
import { toast } from '../utils/toast'

const router = useRouter()
const items = ref([])
const loading = ref(true)

const checkedItems = computed(() => items.value.filter((i) => i.checked === 1 && i.valid))
const allChecked = computed(() => items.value.length > 0 && items.value.every((i) => i.checked === 1))
const total = computed(() => checkedItems.value.reduce((s, i) => s + Number(i.subtotal), 0))

async function load() {
  loading.value = true
  try {
    items.value = await getCart()
  } catch (e) {
    items.value = []
  } finally {
    loading.value = false
  }
}

async function toggle(it, checked) {
  try {
    await updateCartItem(it.id, { checked: checked ? 1 : 0 })
    it.checked = checked ? 1 : 0
  } catch (e) {
    toast(e.message || '更新失败', 'error')
  }
}

async function toggleAll(checked) {
  for (const it of items.value) {
    if (it.valid && (it.checked === 1) !== checked) {
      await toggle(it, checked)
    }
  }
}

async function changeQty(it, qty) {
  try {
    await updateCartItem(it.id, { quantity: qty })
    it.quantity = qty
    it.subtotal = Number(it.price) * qty
  } catch (e) {
    toast(e.message || '更新失败', 'error')
  }
}

async function remove(it) {
  try {
    await deleteCartItem(it.id)
    items.value = items.value.filter((x) => x.id !== it.id)
  } catch (e) {
    toast(e.message || '删除失败', 'error')
  }
}

async function onClear() {
  try {
    await clearCart()
    items.value = []
    toast('购物车已清空', 'success')
  } catch (e) {
    toast(e.message || '操作失败', 'error')
  }
}

function goCheckout() {
  router.push('/checkout')
}

onMounted(load)
</script>

<style scoped>
.cart-row { display: flex; align-items: center; gap: 12px; padding: 14px 0; border-bottom: 1px solid var(--line, #EEF1F5); }
.cart-row:last-child { border-bottom: 0; }
.cart-row.invalid { opacity: .55; }
.cr-img { width: 54px; height: 54px; border-radius: 10px; background: #FFF3EA; display: flex;
  align-items: center; justify-content: center; overflow: hidden; font-weight: 700; color: #FF7A45; }
.cr-img img { max-width: 100%; max-height: 100%; object-fit: contain; }
.cr-info { flex: 1; min-width: 0; }
.cr-name { font-weight: 600; font-size: 14px; }
.cr-sku { font-size: 12px; margin-top: 2px; }
.cr-price { width: 80px; font-size: 13px; color: var(--muted, #6B7280); }
.cr-sub { width: 90px; text-align: right; font-weight: 650; color: #FF5A1F; }
.stepper { display: inline-flex; align-items: center; gap: 6px; border: 1px solid var(--line, #E7EAF0);
  border-radius: 8px; padding: 2px 6px; }
.stepper button { border: 0; background: transparent; cursor: pointer; display: inline-flex; padding: 2px; }
.stepper span { min-width: 20px; text-align: center; font-size: 13px; }
.icon-btn { border: 0; background: transparent; cursor: pointer; color: #9CA3AF; padding: 4px; }
.icon-btn:hover { color: #EF4444; }
.cart-foot { display: flex; align-items: center; gap: 14px; margin-top: 14px; padding: 14px 18px; }
.cf-total b { color: #FF5A1F; font-size: 20px; }
.grow { flex: 1; }
</style>
