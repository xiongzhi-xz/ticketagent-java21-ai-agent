import axios from 'axios'
import { getToken, removeToken } from './auth'

const request = axios.create({
  baseURL: '/api',
  timeout: 60000,
})

request.interceptors.request.use(config => {
  const token = getToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

request.interceptors.response.use(
  res => {
    const data = res.data
    if (data.code !== 0) {
      ElMessage.error(data.message || '请求失败')
      if (data.code === 1002 || data.code === 1003) {
        removeToken()
        window.location.href = '/login'
      }
      return Promise.reject(new Error(data.message))
    }
    return data.data
  },
  err => {
    if (err.response?.status === 401 || err.response?.status === 403) {
      removeToken()
      window.location.href = '/login'
    }
    return Promise.reject(err)
  }
)

// 避免循环依赖，延迟导入 Element Plus
let ElMessage
async function getElMessage() {
  if (!ElMessage) {
    const mod = await import('element-plus')
    ElMessage = mod.ElMessage
  }
  return ElMessage
}

// 在拦截器中使用同步引用（因为 main.js 已全局注册）
import { ElMessage as Msg } from 'element-plus'

const request2 = axios.create({ baseURL: '/api', timeout: 60000 })

request2.interceptors.request.use(config => {
  const token = getToken()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

request2.interceptors.response.use(
  res => {
    const data = res.data
    if (data.code !== 0) {
      Msg.error(data.message || '请求失败')
      if (data.code === 1002 || data.code === 1003) {
        removeToken()
        window.location.href = '/login'
      }
      return Promise.reject(new Error(data.message))
    }
    return data.data
  },
  err => {
    if (err.response?.status === 401 || err.response?.status === 403) {
      removeToken()
      window.location.href = '/login'
    }
    Msg.error(err.response?.data?.message || '网络错误')
    return Promise.reject(err)
  }
)

export default request2
