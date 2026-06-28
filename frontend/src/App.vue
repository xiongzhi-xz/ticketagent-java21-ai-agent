<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getUser, removeToken } from './utils/auth'

const route = useRoute()
const router = useRouter()
const user = getUser()

const isLogin = computed(() => route.path === '/login')

function handleLogout() {
  removeToken()
  router.push('/login')
}
</script>

<template>
  <el-container v-if="!isLogin" style="min-height: 100vh">
    <el-header style="display:flex;align-items:center;justify-content:space-between;background:#409EFF;color:#fff">
      <span style="font-size:18px;font-weight:bold">TicketAgent 智能客服</span>
      <div v-if="user" style="display:flex;align-items:center;gap:12px">
        <span>{{ user.nickname || user.username }}（{{ user.role }}）</span>
        <el-button type="warning" size="small" @click="handleLogout">退出</el-button>
      </div>
    </el-header>
    <el-main>
      <router-view />
    </el-main>
  </el-container>
  <router-view v-else />
</template>
