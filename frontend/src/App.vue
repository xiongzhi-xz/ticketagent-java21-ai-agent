<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ChatDotRound, DataAnalysis, SwitchButton, Tickets } from '@element-plus/icons-vue'
import { getUser, removeToken } from './utils/auth'

const route = useRoute()
const router = useRouter()

const isLogin = computed(() => route.path === '/login')
const user = computed(() => {
  route.path
  return getUser()
})

const pageMeta = computed(() => {
  const map = {
    '/ask': ['智能提问', 'RAG 答复、置信度判断和转人工入口'],
    '/tickets': ['坐席工单台', '认领、处理、答复和知识候选提交'],
    '/dashboard': ['管理看板', '业务指标、知识审核和低置信度问题复盘'],
  }
  return map[route.path] || ['TicketAgent', 'AI 客服工单闭环']
})

const navItems = computed(() => {
  const role = user.value?.role
  const items = [
    { path: '/ask', label: '智能提问', icon: ChatDotRound, roles: ['USER'] },
    { path: '/tickets', label: '工单台', icon: Tickets, roles: ['AGENT'] },
    { path: '/dashboard', label: '管理看板', icon: DataAnalysis, roles: ['ADMIN'] },
  ]
  return items.filter((item) => !role || item.roles.includes(role))
})

function handleLogout() {
  removeToken()
  router.push('/login')
}
</script>

<template>
  <router-view v-if="isLogin" />

  <div v-else class="app-shell">
    <aside class="app-sidebar">
      <div class="brand-block">
        <div class="brand-mark">TA</div>
        <div>
          <p class="brand-name">TicketAgent</p>
          <p class="brand-subtitle">Service Desk AI</p>
        </div>
      </div>

      <nav class="app-nav" aria-label="主导航">
        <button
          v-for="item in navItems"
          :key="item.path"
          class="nav-item"
          :class="{ active: route.path === item.path }"
          type="button"
          @click="router.push(item.path)"
        >
          <el-icon><component :is="item.icon" /></el-icon>
          <span>{{ item.label }}</span>
        </button>
      </nav>

      <div class="sidebar-status">
        <p class="status-kicker">当前链路</p>
        <p class="status-title">Ask -> Handoff -> Review</p>
        <p class="status-copy">低置信度问题进入人工处理，解决后回流为知识。</p>
      </div>
    </aside>

    <section class="workspace">
      <header class="topbar">
        <div>
          <p class="page-kicker">AI Service Desk</p>
          <h1>{{ pageMeta[0] }}</h1>
          <p>{{ pageMeta[1] }}</p>
        </div>
        <div v-if="user" class="user-panel">
          <div class="user-avatar">{{ user.nickname?.slice(0, 1) || user.username?.slice(0, 1) || 'U' }}</div>
          <div class="user-copy">
            <strong>{{ user.nickname || user.username }}</strong>
            <span>{{ user.role }}</span>
          </div>
          <el-button :icon="SwitchButton" plain @click="handleLogout">退出</el-button>
        </div>
      </header>

      <main class="workspace-main">
        <router-view />
      </main>
    </section>
  </div>
</template>
