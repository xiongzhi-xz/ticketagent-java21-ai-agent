<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { login } from '../api/auth'
import { setToken, setUser, getRole } from '../utils/auth'
import { ElMessage } from 'element-plus'

const router = useRouter()
const form = ref({ username: '', password: '' })
const loading = ref(false)

async function handleLogin() {
  if (!form.value.username || !form.value.password) {
    return ElMessage.warning('请输入用户名和密码')
  }
  loading.value = true
  try {
    const data = await login(form.value.username, form.value.password)
    setToken(data.token)
    setUser(data)

    ElMessage.success('登录成功')

    // 根据角色跳转
    const role = data.role
    if (role === 'USER') router.push('/ask')
    else if (role === 'AGENT') router.push('/tickets')
    else if (role === 'ADMIN') router.push('/dashboard')
    else router.push('/')
  } catch {
    // error handled by interceptor
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div style="display:flex;justify-content:center;align-items:center;min-height:100vh;background:#f5f5f5">
    <el-card style="width:400px">
      <template #header>
        <h2 style="text-align:center;margin:0">TicketAgent 登录</h2>
      </template>
      <el-form :model="form" @keyup.enter="handleLogin">
        <el-form-item label="用户名">
          <el-input v-model="form.username" placeholder="user / agent / admin" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="form.password" type="password" placeholder="user123 / agent123 / admin123" show-password />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="loading" style="width:100%" @click="handleLogin">登录</el-button>
        </el-form-item>
      </el-form>
      <div style="color:#999;font-size:12px;text-align:center">
        演示账号：user/user123 · agent/agent123 · admin/admin123
      </div>
    </el-card>
  </div>
</template>
