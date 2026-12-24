<template>
  <div>
    <PageHeader :title="product?.name || '商品详情'" :subtitle="product?.subtitle || ''" :icon="Store">
      <router-link to="/mall" class="btn ghost sm">返回商城</router-link>
    </PageHeader>

    <div v-if="loading" class="panel" style="padding: 24px"><span class="spinner" /> 加载中…</div>
    <div v-else-if="!product" class="empty">商品不存在或已下架</div>
    <div v-else class="detail-wrap">
      <div class="panel detail-cover">
        <img v-if="product.coverUrl" :src="product.coverUrl" :alt="product.name" />
        <span class="tag" :class="product.productType === 'VIRTUAL' ? 'tag-virtual' : 'tag-physical'">
          {{ product.productType === 'VIRTUAL' ? '虚拟商品' : '实物商品' }}
        </span>
      </div>

      <div class="panel detail-info">
        <h2 class="di-name">{{ product.name }}</h2>
        <p class="di-desc">{{ product.description || '暂无描述' }}</p>

        <div class="di-price">
          <span class="price">¥{{ Number(currentSku?.price || 0).toFixed(2) }}</span>
          <span v-if="currentSku?.originalPrice" class="origin">¥{{ Number(currentSku.originalPrice).toFixed(2) }}</span>
          <span class="muted" style="margin-left: auto">库存 {{ currentSku?.stock ?? 0 }}</span>
        </div>

        <div class="field">
          <label>规格</label>
          <div class="chips">
            <button v-for="s in skus" :key="s.id" class="chip" :class="{ on: skuId === s.id }"
                    :disabled="s.stock <= 0" @click="skuId = s.id">{{ s.name }}</button>
          </div>
        </div>

        <div class="field">
          <label>数量</label>
          <div class="stepper">
            <button :disabled="quantity <= 1" @click="quantity--"><Minus :size="14" /></button>
            <span>{{ quantity }}</span>
            <button :disabled="quantity >= maxQty" @click="quantity++"><Plus :size="14" /></button>
            <span class="muted" style="margin-left: 8px; font-size: 12px">
              {{ product.productType === 'VIRTUAL' ? '虚拟商品每单限购 1 件' : `最多可购 ${maxQty} 件` }}
            </span>
          </div>
        </div>

        <div class="row" style="gap: 10px; margin-top: 16px">
          <button class="btn ghost" :disabled="!currentSku || currentSku.stock <= 0" @click="onAddCart">
            <ShoppingCart :size="15" />加入购物车
          </button>
          <button class="btn" :disabled="!currentSku || currentSku.stock <= 0" @click="onBuyNow">
            <Zap :size="15" />立即购买
          </button>
        </div>
        <div v-if="product.productType === 'VIRTUAL'" class="muted" style="margin-top: 10px; font-size: 12px">
          支付成功后立即发放到「我的权益」，会员类商品有效期自动顺延。
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Store, ShoppingCart, Zap, Minus, Plus } from 'lucide-vue-next'
import PageHeader from '../components/PageHeader.vue'
import { getProduct, addCartItem } from '../api/mall'
import { toast } from '../utils/toast'

const route = useRoute()
const router = useRouter()
const product = ref(null)
const skus = ref([])
const skuId = ref(null)
const quantity = ref(1)
const loading = ref(true)

const currentSku = computed(() => skus.value.find((s) => s.id === skuId.value) || null)
const maxQty = computed(() => {
  if (!currentSku.value) return 1
  if (product.value?.productType === 'VIRTUAL') return 1
  return Math.max(1, Math.min(99, currentSku.value.stock || 1))
})

async function load() {
  loading.value = true
  try {
    const data = await getProduct(route.params.id)
    product.value = data.product
    skus.value = data.skus || []
    const firstAvailable = skus.value.find((s) => s.stock > 0) || skus.value[0]
    skuId.value = firstAvailable?.id || null
  } catch (e) {
    product.value = null
  } finally {
    loading.value = false
  }
}

async function onAddCart() {
  try {
    await addCartItem({ skuId: skuId.value, quantity: quantity.value })
    toast('已加入购物车', 'success')
  } catch (e) {
    toast(e.message || '加入购物车失败', 'error')
  }
}

function onBuyNow() {
  router.push({ path: '/checkout', query: { items: `${skuId.value}:${quantity.value}` } })
}

onMounted(load)
</script>

<style scoped>
.detail-wrap { display: grid; grid-template-columns: 1fr 1.2fr; gap: 16px; }
@media (max-width: 760px) { .detail-wrap { grid-template-columns: 1fr; } }
.detail-cover { position: relative; display: flex; align-items: center; justify-content: center; min-height: 260px;
  background: linear-gradient(135deg, #FFF3EA, #FFE2D1); }
.detail-cover img { max-width: 80%; max-height: 240px; object-fit: contain; }
.detail-cover .tag { position: absolute; left: 14px; top: 14px; }
.di-name { margin: 0 0 6px; font-size: 20px; }
.di-desc { margin: 0 0 14px; color: var(--muted, #6B7280); font-size: 13.5px; line-height: 1.6; }
.di-price { display: flex; align-items: baseline; gap: 10px; padding: 12px 14px; border-radius: 12px;
  background: #FFF7F2; margin-bottom: 14px; }
.di-price .price { color: #FF5A1F; font-size: 26px; font-weight: 800; }
.di-price .origin { color: #9CA3AF; text-decoration: line-through; font-size: 13px; }
.stepper { display: inline-flex; align-items: center; gap: 10px; border: 1px solid var(--line, #E7EAF0);
  border-radius: 10px; padding: 4px 8px; }
.stepper button { border: 0; background: transparent; cursor: pointer; display: inline-flex; padding: 4px; }
.stepper span { min-width: 22px; text-align: center; font-weight: 600; }
.tag-physical { background: #EEF2FF; color: #4F46E5; }
.tag-virtual { background: #FFF4E5; color: #B45309; }
</style>
