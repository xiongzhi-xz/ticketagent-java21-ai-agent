<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CircleCheck, DocumentChecked, EditPen, RefreshRight, Tickets } from '@element-plus/icons-vue'
import { claimTicket, closeTicket, getTickets, nominateKnowledge, resolveTicket, startProgress } from '../api/ticket'

const tickets = ref([])
const statusFilter = ref('OPEN')
const resolution = ref('')
const activeTicket = ref(null)
const resolveDialogVisible = ref(false)

const statusOptions = [
  ['OPEN', '待认领'],
  ['ASSIGNED', '已认领'],
  ['IN_PROGRESS', '处理中'],
  ['RESOLVED', '已解决'],
  ['KNOWLEDGE_NOMINATED', '知识候选'],
  ['CLOSED', '已关闭'],
]

const activeCount = computed(() => tickets.value.length)
const unresolvedCount = computed(() => tickets.value.filter((item) => ['OPEN', 'ASSIGNED', 'IN_PROGRESS'].includes(item.status)).length)
const knowledgeReadyCount = computed(() => tickets.value.filter((item) => item.status === 'RESOLVED').length)

function statusLabel(status) {
  return Object.fromEntries(statusOptions)[status] || status
}

function statusTag(status) {
  const map = {
    OPEN: 'danger',
    ASSIGNED: 'warning',
    IN_PROGRESS: '',
    RESOLVED: 'success',
    KNOWLEDGE_NOMINATED: 'info',
    CLOSED: 'info',
  }
  return map[status] || ''
}

async function loadTickets() {
  try {
    tickets.value = await getTickets(statusFilter.value)
  } catch {
    // handled by interceptor
  }
}

async function handleClaim(id) {
  await claimTicket(id)
  ElMessage.success('认领成功')
  loadTickets()
}

async function handleStart(id) {
  await startProgress(id)
  ElMessage.success('开始处理')
  loadTickets()
}

function openResolveDialog(ticket) {
  activeTicket.value = ticket
  resolution.value = ''
  resolveDialogVisible.value = true
}

async function handleResolve() {
  if (!resolution.value.trim()) return ElMessage.warning('请输入答复')
  await resolveTicket(activeTicket.value.id, resolution.value)
  resolveDialogVisible.value = false
  ElMessage.success('答复已提交')
  loadTickets()
}

async function handleNominate(id) {
  await nominateKnowledge(id)
  ElMessage.success('已提交知识候选')
  loadTickets()
}

async function handleClose(id) {
  await ElMessageBox.confirm('确定关闭此工单（不沉淀知识）？', '确认')
  await closeTicket(id)
  ElMessage.success('工单已关闭')
  loadTickets()
}

onMounted(() => {
  loadTickets()
})
</script>

<template>
  <div class="page-grid">
    <section class="metric-grid">
      <article class="metric-card">
        <p class="metric-label">当前列表</p>
        <p class="metric-value">{{ activeCount }}</p>
      </article>
      <article class="metric-card">
        <p class="metric-label">待处理</p>
        <p class="metric-value">{{ unresolvedCount }}</p>
      </article>
      <article class="metric-card">
        <p class="metric-label">可沉淀</p>
        <p class="metric-value">{{ knowledgeReadyCount }}</p>
      </article>
      <article class="metric-card">
        <p class="metric-label">当前状态</p>
        <p class="metric-value">{{ statusLabel(statusFilter) }}</p>
      </article>
    </section>

    <section class="panel panel-pad">
      <div class="toolbar">
        <div>
          <p class="section-kicker">Ticket queue</p>
          <h2 class="section-title">工单处理队列</h2>
          <p class="section-copy">坐席从待认领开始推进状态，解决后可提交知识候选。</p>
        </div>
        <el-button :icon="RefreshRight" plain @click="loadTickets">刷新</el-button>
      </div>

      <div class="filter-row">
        <el-radio-group v-model="statusFilter" @change="loadTickets">
          <el-radio-button v-for="[value, label] in statusOptions" :key="value" :value="value">{{ label }}</el-radio-button>
        </el-radio-group>
      </div>
    </section>

    <section class="panel table-panel">
      <el-table :data="tickets" stripe>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="question" label="用户问题" min-width="260" show-overflow-tooltip />
        <el-table-column prop="category" label="分类" width="110" />
        <el-table-column prop="status" label="状态" width="130">
          <template #default="{ row }">
            <el-tag :type="statusTag(row.status)" size="small">{{ statusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="resolution" label="人工答复" min-width="240" show-overflow-tooltip />
        <el-table-column label="操作" width="360" fixed="right">
          <template #default="{ row }">
            <div class="button-row">
              <el-button v-if="row.status === 'OPEN'" :icon="Tickets" type="primary" size="small" @click="handleClaim(row.id)">认领</el-button>
              <el-button v-if="row.status === 'ASSIGNED'" :icon="EditPen" type="warning" size="small" @click="handleStart(row.id)">开始处理</el-button>
              <el-button v-if="row.status === 'IN_PROGRESS'" :icon="CircleCheck" type="success" size="small" @click="openResolveDialog(row)">提交答复</el-button>
              <el-button v-if="row.status === 'RESOLVED'" :icon="DocumentChecked" size="small" @click="handleNominate(row.id)">沉淀知识</el-button>
              <el-button v-if="row.status === 'RESOLVED'" type="info" size="small" @click="handleClose(row.id)">关闭</el-button>
              <span v-if="!['OPEN', 'ASSIGNED', 'IN_PROGRESS', 'RESOLVED'].includes(row.status)" class="empty-copy">无待办操作</span>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <el-dialog v-model="resolveDialogVisible" title="提交人工答复" width="560px">
      <el-input v-model="resolution" type="textarea" :rows="5" placeholder="输入人工处理结论，将用于后续知识候选生成。" />
      <template #footer>
        <el-button @click="resolveDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="handleResolve">提交答复</el-button>
      </template>
    </el-dialog>
  </div>
</template>
