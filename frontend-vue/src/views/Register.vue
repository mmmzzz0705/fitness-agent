<template>
  <AuthLayout title="创建账号" subtitle="开始记录你的每一次训练">
    <form @submit.prevent="submit" novalidate>
      <div class="field">
        <label for="reg-username">用户名</label>
        <div class="input-wrap">
          <svg class="ic" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
            <circle cx="12" cy="8" r="4" /><path d="M4 20c0-3.3 3.6-6 8-6s8 2.7 8 6" />
          </svg>
          <input id="reg-username" class="input" v-model.trim="username" placeholder="3-20 位字母、数字或下划线" autocomplete="username" autofocus />
        </div>
      </div>

      <div class="field">
        <label for="reg-nickname">昵称 <span style="color: var(--ink-3); font-weight: 400">（可选）</span></label>
        <div class="input-wrap">
          <svg class="ic" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
            <path d="M4 20c0-3.3 3.6-6 8-6s8 2.7 8 6" /><circle cx="12" cy="8" r="4" />
          </svg>
          <input id="reg-nickname" class="input" v-model.trim="nickname" placeholder="显示名称，不填默认用用户名" autocomplete="nickname" />
        </div>
      </div>

      <div class="field">
        <label for="reg-password">密码</label>
        <div class="input-wrap">
          <svg class="ic" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
            <rect x="5" y="11" width="14" height="9" rx="2" /><path d="M8 11V8a4 4 0 0 1 8 0v3" />
          </svg>
          <input id="reg-password" class="input" :type="showPwd ? 'text' : 'password'" v-model="password" placeholder="至少 8 位，含字母和数字" autocomplete="new-password" />
          <button type="button" class="toggle" @click="showPwd = !showPwd">{{ showPwd ? '隐藏' : '显示' }}</button>
        </div>
      </div>

      <div class="field">
        <label for="reg-confirm">确认密码</label>
        <div class="input-wrap">
          <svg class="ic" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round">
            <rect x="5" y="11" width="14" height="9" rx="2" /><path d="M8 11V8a4 4 0 0 1 8 0v3" /><path d="M9.5 15.5l1.8 1.8 3.2-3.4" />
          </svg>
          <input id="reg-confirm" class="input" :type="showPwd ? 'text' : 'password'" v-model="confirm" placeholder="再次输入密码" autocomplete="new-password" />
        </div>
      </div>

      <p v-if="error" class="auth-error"><i>!</i>{{ error }}</p>

      <button class="btn auth-submit" :disabled="loading">
        <span v-if="loading" class="spinner"></span>{{ loading ? '注册中...' : '注 册' }}
      </button>
    </form>

    <div class="form-foot">已有账号？<router-link to="/login">去登录</router-link></div>
  </AuthLayout>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import AuthLayout from '../components/AuthLayout.vue'
import { register } from '../api/auth'

const router = useRouter()
const username = ref('')
const nickname = ref('')
const password = ref('')
const confirm = ref('')
const showPwd = ref(false)
const loading = ref(false)
const error = ref('')

function validate() {
  if (!/^[a-zA-Z0-9_]{3,20}$/.test(username.value)) return '用户名需为 3-20 位字母、数字或下划线'
  if (password.value.length < 8) return '密码长度至少 8 位'
  if (!/(?=.*[A-Za-z])(?=.*\d)/.test(password.value)) return '密码需同时包含字母和数字'
  if (password.value !== confirm.value) return '两次输入的密码不一致'
  return ''
}

async function submit() {
  error.value = ''
  const msg = validate()
  if (msg) {
    error.value = msg
    return
  }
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
    error.value = e.message || '注册失败，请稍后重试'
  } finally {
    loading.value = false
  }
}
</script>
