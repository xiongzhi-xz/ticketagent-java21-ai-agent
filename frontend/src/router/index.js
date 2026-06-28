import { createRouter, createWebHistory } from 'vue-router'
import { getToken, getRole } from '../utils/auth'

const routes = [
  { path: '/login', name: 'Login', component: () => import('../views/Login.vue'), meta: { public: true } },
  { path: '/ask', name: 'Ask', component: () => import('../views/AskView.vue'), meta: { role: 'USER' } },
  { path: '/tickets', name: 'Tickets', component: () => import('../views/TicketView.vue'), meta: { role: 'AGENT' } },
  { path: '/dashboard', name: 'Dashboard', component: () => import('../views/DashboardView.vue'), meta: { role: 'ADMIN' } },
  { path: '/', redirect: '/ask' },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

router.beforeEach((to, from, next) => {
  if (to.meta.public) return next()

  const token = getToken()
  if (!token) return next('/login')

  const role = getRole()
  if (to.meta.role && to.meta.role !== role) {
    // 角色不匹配，跳转到对应首页
    if (role === 'USER') return next('/ask')
    if (role === 'AGENT') return next('/tickets')
    if (role === 'ADMIN') return next('/dashboard')
    return next('/login')
  }
  next()
})

export default router
