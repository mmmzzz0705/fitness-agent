<template>
  <div class="auth-page">
    <div class="auth-card">
      <div class="logo">F</div>
      <h1>创建账号</h1>
      <h2>开始记录你的每一次训练</h2>
      <form @submit.prevent="submit">
        <input class="input" v-model="username" placeholder="用户名（3-50 位）" autocomplete="username" />
        <input class="input" v-model="nickname" placeholder="昵称（可选）" />
        <input class="input" v-model="password" type="password" placeholder="密码（至少 6 位）" autocomplete="new-password" />
        <button class="btn" :disabled="loading">{{ loading ? '注册中...' : '注册' }}</button>
        <p v-if="error" class="error">{{ error }}</p>
      </form>
      <router-link class="link" to="/login">已有账号？去登录</router-link>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { register } from '../api/auth'

const router = useRouter()
const username = ref('')
const nickname = ref('')
const password = ref('')
const loading = ref(false)
const error = ref('')

async function submit() {
  error.value = ''
  loading.value = true
  try {
    const data = await register({
      username: username.value,
      password: password.value,
      nickname: nickname.value || null,
    })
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
