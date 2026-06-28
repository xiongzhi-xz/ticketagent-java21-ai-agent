<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getTickets, claimTicket, startProgress, resolveTicket, nominateKnowledge, closeTicket } from '../api/ticket'

const tickets = ref([])
const statusFilter = ref('OPEN')
const resolution = ref('')
const activeTicket = ref(null)
const resolveDialogVisible = ref(false)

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

function statusTag(status) {
  const map = {
    OPEN: '', ASSIGNED: 'warning', IN_PROGRESS: '',
    RESOLVED: 'success', KNOWLEDGE_NOMINATED: 'info', CLOSED: 'info',
  }
  return map[status] || ''
}

onMounted(() => {
  loadTickets()
})
</script>

<template>
  <div style="max-width:1000px;margin:0 auto;padding:20px">
    <h2>坐席工单台</h2>

    <div style="margin-bottom:16px">
      <el-radio-group v-model="statusFilter" @change="loadTickets">
        <el-radio-button value="OPEN">待认领</el-radio-button>
        <el-radio-button value="ASSIGNED">已认领</el-radio-button>
        <el-radio-button value="IN_PROGRESS">处理中</el-radio-button>
        <el-radio-button value="RESOLVED">已解决</el-radio-button>
        <el-radio-button value="KNOWLEDGE_NOMINATED">知识候选</el-radio-button>
        <el-radio-button value="CLOSED">已关闭</el-radio-button>
      </el-radio-group>
    </div>

    <el-table :data="tickets" stripe>
      <el-table-column prop="id" label="ID" width="80" />
      <el-table-column prop="question" label="问题" min-width="200" />
      <el-table-column prop="category" label="分类" width="100" />
      <el-table-column prop="status" label="状态" width="150">
        <template #default="{ row }">
          <el-tag :type="statusTag(row.status)" size="small">{{ row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="resolution" label="答复" min-width="200" show-overflow-tooltip />
      <el-table-column label="操作" width="320" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.status === 'OPEN'" type="primary" size="small" @click="handleClaim(row.id)">认领</el-button>
          <el-button v-if="row.status === 'ASSIGNED'" type="warning" size="small" @click="handleStart(row.id)">开始处理</el-button>
          <el-button v-if="row.status === 'IN_PROGRESS'" type="success" size="small" @click="openResolveDialog(row)">提交答复</el-button>
          <el-button v-if="row.status === 'RESOLVED'" size="small" @click="handleNominate(row.id)">沉淀知识</el-button>
          <el-button v-if="row.status === 'RESOLVED'" type="info" size="small" @click="handleClose(row.id)">关闭</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 答复弹窗 -->
    <el-dialog v-model="resolveDialogVisible" title="提交答复" width="500px">
      <el-input v-model="resolution" type="textarea" :rows="4" placeholder="输入人工答复内容" />
      <template #footer>
        <el-button @click="resolveDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="handleResolve">提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>
