<template>
  <AuthLayout title="欢迎回来" subtitle="登录你的账号，继续今天的训练">
    <form @submit.prevent="submit" novalidate>
      <div class="field">
        <label for="login-username">用户名</label>
        <div class="input-wrap">
          <svg class="ic" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
            <circle cx="12" cy="8" r="4" /><path d="M4 20c0-3.3 3.6-6 8-6s8 2.7 8 6" />
          </svg>
          <input id="login-username" class="input" v-model.trim="username" placeholder="请输入用户名" autocomplete="username" autofocus />
        </div>
      </div>

      <div class="field">
        <label for="login-password">密码</label>
        <div class="input-wrap">
          <svg class="ic" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
            <rect x="5" y="11" width="14" height="9" rx="2" /><path d="M8 11V8a4 4 0 0 1 8 0v3" />
          </svg>
          <input id="login-password" class="input" :type="showPwd ? 'text' : 'password'" v-model="password" placeholder="请输入密码" autocomplete="current-password" />
          <button type="button" class="toggle" @click="showPwd = !showPwd">{{ showPwd ? '隐藏' : '显示' }}</button>
        </div>
      </div>

      <p v-if="error" class="auth-error"><i>!</i>{{ error }}</p>

      <button class="btn auth-submit" :disabled="loading">
        <span v-if="loading" class="spinner"></span>{{ loading ? '登录中...' : '登 录' }}
      </button>
    </form>

    <div v-if="showDemo" class="demo-hint">
      <span>演示账号：demo / demo1234</span>
      <button class="link-btn" @click="fillDemo">一键填入</button>
    </div>

    <div class="form-foot">还没有账号？<router-link to="/register">立即注册</router-link></div>
  </AuthLayout>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import AuthLayout from '../components/AuthLayout.vue'
import { login } from '../api/auth'

const router = useRouter()
// 仅本地开发或显式开启 VITE_SHOW_DEMO 时展示演示账号，生产环境默认隐藏
const showDemo = import.meta.env.DEV || import.meta.env.VITE_SHOW_DEMO === 'true'
const username = ref('')
const password = ref('')
const showPwd = ref(false)
const loading = ref(false)
const error = ref('')

function fillDemo() {
  username.value = 'demo'
  password.value = 'demo1234'
  error.value = ''
}

async function submit() {
  error.value = ''
  if (!username.value || !password.value) {
    error.value = '请输入用户名和密码'
    return
  }
  loading.value = true
  try {
    const data = await login({ username: username.value, password: password.value })
    localStorage.setItem('token', data.token)
    localStorage.setItem('user', JSON.stringify(data.user))
    router.push('/')
  } catch (e) {
    error.value = e.message || '登录失败，请稍后重试'
  } finally {
    loading.value = false
  }
}
</script>
