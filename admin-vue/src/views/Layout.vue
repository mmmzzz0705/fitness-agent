<template>
  <el-container class="layout">
    <el-aside width="200px" class="aside">
      <div class="brand">Fitness 商城后台</div>
      <el-menu :default-active="$route.path" router background-color="#1f2430" text-color="#cfd6e4"
               active-text-color="#ff7a45">
        <el-menu-item index="/categories">分类管理</el-menu-item>
        <el-menu-item index="/products">商品管理</el-menu-item>
        <el-menu-item index="/seckill">秒杀管理</el-menu-item>
        <el-menu-item index="/coupons">优惠券</el-menu-item>
        <el-menu-item index="/orders">订单管理</el-menu-item>
        <el-menu-item index="/refunds">退款审核</el-menu-item>
        <el-menu-item index="/risk">风控黑名单</el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <span class="title">{{ $route.meta.title || '管理后台' }}</span>
        <div class="right">
          <span class="muted">{{ user?.nickname || user?.username }}</span>
          <el-button size="small" @click="logout">退出登录</el-button>
        </div>
      </el-header>
      <el-main>
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'

const router = useRouter()
const user = ref(JSON.parse(localStorage.getItem('admin_user') || 'null'))

function logout() {
  localStorage.removeItem('admin_token')
  localStorage.removeItem('admin_user')
  router.push('/login')
}
</script>

<style scoped>
.layout { height: 100%; }
.aside { background: #1f2430; }
.brand { color: #fff; font-weight: 700; font-size: 15px; padding: 18px 16px; }
.aside :deep(.el-menu) { border-right: 0; }
.header { display: flex; align-items: center; justify-content: space-between; background: #fff;
  border-bottom: 1px solid #ebeef5; }
.title { font-weight: 650; font-size: 15px; }
.right { display: flex; align-items: center; gap: 10px; }
</style>
