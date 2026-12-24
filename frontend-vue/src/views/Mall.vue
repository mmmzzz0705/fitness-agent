<template>
  <div>
    <PageHeader title="健身商城" subtitle="补剂 · 装备 · 会员课程" :icon="Store">
      <router-link to="/cart" class="btn ghost sm"><ShoppingCart :size="15" />购物车</router-link>
      <router-link to="/orders" class="btn ghost sm"><Package :size="15" />我的订单</router-link>
    </PageHeader>

    <!-- 秒杀入口 -->
    <router-link to="/seckill" class="seckill-banner">
      <div>
        <div class="sb-title"><Zap :size="18" />限时秒杀</div>
        <div class="sb-sub">蛋白粉 ¥99 起 · 每人限购 · 整点开抢</div>
      </div>
      <span class="btn sm">去抢购 <ChevronRight :size="14" /></span>
    </router-link>

    <!-- 分类 -->
    <div class="chips" style="margin: 14px 0">
      <button class="chip" :class="{ on: categoryId === null }" @click="selectCategory(null)">全部</button>
      <button v-for="c in categories" :key="c.id" class="chip" :class="{ on: categoryId === c.id }"
              @click="selectCategory(c.id)">{{ c.name }}</button>
    </div>

    <div v-if="loading" class="panel" style="padding: 24px"><span class="spinner" /> 加载中…</div>
    <div v-else-if="!products.length" class="empty">该分类暂无商品</div>
    <div v-else class="product-grid">
      <router-link v-for="p in products" :key="p.id" :to="`/mall/product/${p.id}`" class="product-card">
        <div class="pc-cover">
          <img v-if="p.coverUrl" :src="p.coverUrl" :alt="p.name" @error="onImgError" />
          <div v-else class="pc-placeholder">{{ p.name.slice(0, 1) }}</div>
          <span class="tag pc-type" :class="p.productType === 'VIRTUAL' ? 'tag-virtual' : 'tag-physical'">
            {{ p.productType === 'VIRTUAL' ? virtualLabel(p.virtualType) : '实物' }}
          </span>
        </div>
        <div class="pc-body">
          <div class="pc-name">{{ p.name }}</div>
          <div class="pc-sub">{{ p.subtitle || '—' }}</div>
          <div class="pc-foot">
            <span class="pc-price">¥{{ formatPrice(p.minPrice) }}<small> 起</small></span>
            <span class="muted pc-sales">已售 {{ p.sales || 0 }}</span>
          </div>
        </div>
      </router-link>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { Store, ShoppingCart, Package, Zap, ChevronRight } from 'lucide-vue-next'
import PageHeader from '../components/PageHeader.vue'
import { getCategories, getProducts, getProduct } from '../api/mall'

const categories = ref([])
const products = ref([])
const categoryId = ref(null)
const loading = ref(false)

function formatPrice(v) {
  return Number(v || 0).toFixed(2)
}

function virtualLabel(t) {
  return { MEMBERSHIP: '会员', COURSE: '课程', PLAN: '计划' }[t] || '虚拟'
}

function onImgError(e) {
  e.target.style.display = 'none'
}

async function loadProducts() {
  loading.value = true
  try {
    const params = { page: 1, size: 50 }
    if (categoryId.value) params.categoryId = categoryId.value
    const data = await getProducts(params)
    const list = data.list || []
    // 商品列表接口不含 SKU 价格，这里用详情补一个展示价（小数量下可接受）
    products.value = list.map((p) => ({ ...p, minPrice: 0 }))
    await Promise.all(list.slice(0, 12).map(async (p) => {
      try {
        const d = await getProduct(p.id)
        const prices = (d.skus || []).map((s) => Number(s.price))
        const target = products.value.find((x) => x.id === p.id)
        if (target && prices.length) target.minPrice = Math.min(...prices)
      } catch (e) {
        // 忽略单个商品价格加载失败
      }
    }))
  } catch (e) {
    products.value = []
  } finally {
    loading.value = false
  }
}

function selectCategory(id) {
  categoryId.value = id
  loadProducts()
}

onMounted(async () => {
  try {
    categories.value = await getCategories()
  } catch (e) {
    categories.value = []
  }
  loadProducts()
})
</script>

<style scoped>
.seckill-banner {
  display: flex; align-items: center; justify-content: space-between; gap: 12px;
  padding: 16px 18px; border-radius: 16px; text-decoration: none;
  background: linear-gradient(120deg, #1F2430, #2B3140); color: #fff;
}
.sb-title { display: flex; align-items: center; gap: 6px; font-weight: 700; font-size: 16px; }
.sb-title svg { color: #FFB020; }
.sb-sub { font-size: 12px; opacity: .75; margin-top: 4px; }
.product-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: 14px; }
.product-card { display: flex; flex-direction: column; text-decoration: none; color: inherit;
  background: var(--surface, #fff); border: 1px solid var(--line, #E7EAF0); border-radius: 16px; overflow: hidden; transition: .15s; }
.product-card:hover { transform: translateY(-2px); box-shadow: 0 12px 24px -14px rgba(16, 24, 40, .25); }
.pc-cover { position: relative; height: 130px; background: linear-gradient(135deg, #FFF3EA, #FFE2D1);
  display: flex; align-items: center; justify-content: center; }
.pc-cover img { max-height: 100%; max-width: 100%; object-fit: contain; }
.pc-placeholder { font-size: 36px; font-weight: 800; color: #FF7A45; opacity: .5; }
.pc-type { position: absolute; left: 10px; top: 10px; }
.pc-body { padding: 12px 14px 14px; display: flex; flex-direction: column; gap: 4px; flex: 1; }
.pc-name { font-weight: 650; font-size: 14.5px; }
.pc-sub { font-size: 12px; color: var(--muted, #6B7280); min-height: 16px;
  white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.pc-foot { display: flex; align-items: baseline; justify-content: space-between; margin-top: 6px; }
.pc-price { color: #FF5A1F; font-weight: 750; font-size: 17px; }
.pc-price small { font-size: 11px; font-weight: 500; color: var(--muted, #6B7280); }
.pc-sales { font-size: 11.5px; }
.tag-physical { background: #EEF2FF; color: #4F46E5; }
.tag-virtual { background: #FFF4E5; color: #B45309; }
</style>
