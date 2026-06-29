<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ChatDotRound, Connection, DataAnalysis, DocumentChecked, Lock, User } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { login } from '../api/auth'
import { setToken, setUser } from '../utils/auth'

const router = useRouter()
const form = ref({ username: '', password: '' })
const loading = ref(false)

const accounts = [
  { role: '用户', username: 'user', password: 'user123' },
  { role: '坐席', username: 'agent', password: 'agent123' },
  { role: '管理员', username: 'admin', password: 'admin123' },
]

const flowItems = [
  { icon: ChatDotRound, title: 'RAG 答复', copy: '先检索知识片段，再生成带引用的答复' },
  { icon: Connection, title: '置信度闸门', copy: '相似度、引用和模型自评共同判断' },
  { icon: DocumentChecked, title: '工单处理', copy: '低置信度问题转入坐席工作台' },
  { icon: DataAnalysis, title: '知识回流', copy: '人工解决后审核入库，形成闭环' },
]

const proofItems = [
  ['261', '核心测试'],
  ['3', '角色闭环'],
  ['3', 'MQ 链路'],
]

function fillAccount(account) {
  form.value = { username: account.username, password: account.password }
}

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
  <main class="login-page">
    <div class="login-shell">
      <section class="login-brief">
        <div>
          <div class="login-brand">
            <div class="brand-mark">TA</div>
            <div>
              <h1>TicketAgent</h1>
              <p>企业智能客服工单 Agent 平台</p>
            </div>
          </div>

          <div class="login-headline">
            <h2>把 AI 问答接进真实工单闭环。</h2>
            <p>从用户提问、RAG 答复、低置信度转人工，到坐席处理、管理员审核和知识回流，三角色在同一条业务链路里协作。</p>
          </div>

          <div class="login-proof">
            <div v-for="[value, label] in proofItems" :key="label">
              <strong>{{ value }}</strong>
              <span>{{ label }}</span>
            </div>
          </div>
        </div>

        <div class="flow-strip">
          <article v-for="item in flowItems" :key="item.title" class="flow-item">
            <el-icon size="22"><component :is="item.icon" /></el-icon>
            <strong>{{ item.title }}</strong>
            <span>{{ item.copy }}</span>
          </article>
        </div>
      </section>

      <section class="login-card">
        <h2>登录工作台</h2>
        <p>选择一个演示角色，进入对应业务视图。</p>

        <el-form :model="form" label-position="top" @keyup.enter="handleLogin">
          <el-form-item label="用户名">
            <el-input v-model="form.username" :prefix-icon="User" placeholder="user / agent / admin" />
          </el-form-item>
          <el-form-item label="密码">
            <el-input v-model="form.password" :prefix-icon="Lock" type="password" placeholder="user123 / agent123 / admin123" show-password />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" :loading="loading" class="full-button" @click="handleLogin">进入工作台</el-button>
          </el-form-item>
        </el-form>

        <div class="demo-accounts">
          <button v-for="account in accounts" :key="account.username" class="account-button" type="button" @click="fillAccount(account)">
            <span>{{ account.role }}</span>
            <strong>{{ account.username }} / {{ account.password }}</strong>
          </button>
        </div>
      </section>
    </div>
  </main>
</template>
