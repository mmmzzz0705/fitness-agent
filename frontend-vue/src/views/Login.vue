<template>
  <div class="auth-page">
    <div class="auth-card">
      <div class="logo">F</div>
      <h1>欢迎回来</h1>
      <h2>登录 Fitness Agent，继续你的训练</h2>
      <form @submit.prevent="submit">
        <input class="input" v-model="username" placeholder="用户名" autocomplete="username" />
        <input class="input" v-model="password" type="password" placeholder="密码" autocomplete="current-password" />
        <button class="btn" :disabled="loading">{{ loading ? '登录中...' : '登录' }}</button>
        <p v-if="error" class="error">{{ error }}</p>
      </form>
      <router-link class="link" to="/register">没有账号？去注册</router-link>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { login } from '../api/auth'

const router = useRouter()
const username = ref('')
const password = ref('')
const loading = ref(false)
const error = ref('')

async function submit() {
  error.value = ''
  loading.value = true
  try {
    const data = await login({ username: username.value, password: password.value })
    localStorage.setItem('token', data.token)
    localStorage.setItem('user', JSON.stringify(data.user))
    router.push('/')
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}
</script>
