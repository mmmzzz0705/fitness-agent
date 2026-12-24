<template>
  <div class="login-page">
    <el-card class="login-card">
      <h2>Fitness 商城管理后台</h2>
      <p class="muted" style="margin-bottom: 18px">使用管理员账号登录（需 user.role = ADMIN）</p>
      <el-form @submit.prevent="submit">
        <el-form-item>
          <el-input v-model.trim="form.username" placeholder="用户名" size="large" />
        </el-form-item>
        <el-form-item>
          <el-input v-model="form.password" type="password" show-password placeholder="密码" size="large"
                    @keyup.enter="submit" />
        </el-form-item>
        <el-button type="primary" size="large" style="width: 100%" :loading="loading" @click="submit">
          登录
        </el-button>
      </el-form>
    </el-card>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { login, me } from '../api/admin'

const router = useRouter()
const form = ref({ username: '', password: '' })
const loading = ref(false)

async function submit() {
  if (!form.value.username || !form.value.password) {
    ElMessage.warning('请输入用户名和密码')
    return
  }
  loading.value = true
  try {
    const res = await login(form.value)
    localStorage.setItem('admin_token', res.token)
    const profile = await me()
    if (profile.role !== 'ADMIN') {
      localStorage.removeItem('admin_token')
      ElMessage.error('该账号不是管理员，请先执行 mall_make_admin.py 提升权限')
      return
    }
    localStorage.setItem('admin_user', JSON.stringify(profile))
    ElMessage.success('登录成功')
    router.push('/products')
  } catch (e) {
    ElMessage.error(e.message || '登录失败')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page { height: 100%; display: flex; align-items: center; justify-content: center;
  background: linear-gradient(135deg, #1f2430, #2b3140); }
.login-card { width: 380px; padding: 8px 10px; }
.login-card h2 { margin: 0 0 6px; font-size: 20px; }
</style>
