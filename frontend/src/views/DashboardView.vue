<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { getCandidates, reviewCandidate, ingestCandidate, getDashboard, getFailedQuestions } from '../api/admin'

const candidates = ref([])
const dashboard = ref(null)
const failedQuestions = ref([])
const candidateFilter = ref('PENDING')

async function loadCandidates() {
  try {
    candidates.value = await getCandidates(candidateFilter.value)
  } catch { /* handled */ }
}

async function loadDashboard() {
  try {
    dashboard.value = await getDashboard()
  } catch { /* handled */ }
}

async function loadFailedQuestions() {
  try {
    failedQuestions.value = await getFailedQuestions(10)
  } catch { /* handled */ }
}

async function handleApprove(id) {
  await reviewCandidate(id, 'APPROVE')
  ElMessage.success('审核通过')
  loadCandidates()
  loadDashboard()
}

async function handleReject(id) {
  await reviewCandidate(id, 'REJECT')
  ElMessage.info('已驳回')
  loadCandidates()
}

async function handleIngest(id) {
  await ingestCandidate(id)
  ElMessage.success('入库完成')
  loadCandidates()
  loadDashboard()
}

onMounted(() => {
  loadDashboard()
  loadCandidates()
  loadFailedQuestions()
})
</script>

<template>
  <div style="max-width:1200px;margin:0 auto;padding:20px">
    <h2>管理看板</h2>

    <!-- 指标卡片 -->
    <el-row :gutter="16" v-if="dashboard" style="margin-bottom:20px">
      <el-col :span="4">
        <el-statistic title="提问总数" :value="dashboard.totalQuestions" />
      </el-col>
      <el-col :span="4">
        <el-statistic title="RAG 命中率">
          <template #default>{{ dashboard.ragHitRate }}%</template>
        </el-statistic>
      </el-col>
      <el-col :span="4">
        <el-statistic title="转人工率">
          <template #default>{{ dashboard.handoffRate }}%</template>
        </el-statistic>
      </el-col>
      <el-col :span="4">
        <el-statistic title="待处理工单" :value="dashboard.openTickets" />
      </el-col>
      <el-col :span="4">
        <el-statistic title="待审核候选" :value="dashboard.pendingCandidates" />
      </el-col>
      <el-col :span="4">
        <el-statistic title="Token 消耗" :value="dashboard.totalTokenUsed" />
      </el-col>
    </el-row>

    <!-- 知识候选审核 -->
    <el-card style="margin-bottom:20px">
      <template #header>
        <div style="display:flex;justify-content:space-between;align-items:center">
          <span>知识候选审核</span>
          <el-radio-group v-model="candidateFilter" size="small" @change="loadCandidates">
            <el-radio-button value="PENDING">待审核</el-radio-button>
            <el-radio-button value="APPROVED">已通过</el-radio-button>
            <el-radio-button value="INGESTED">已入库</el-radio-button>
            <el-radio-button value="REJECTED">已驳回</el-radio-button>
          </el-radio-group>
        </div>
      </template>
      <el-table :data="candidates" stripe>
        <el-table-column prop="id" label="ID" width="60" />
        <el-table-column prop="ticketId" label="工单ID" width="80" />
        <el-table-column prop="question" label="问题" min-width="250" show-overflow-tooltip />
        <el-table-column prop="status" label="状态" width="100">
          <template #default="{ row }">
            <el-tag v-if="row.status === 'PENDING'" type="warning" size="small">待审核</el-tag>
            <el-tag v-else-if="row.status === 'APPROVED'" type="success" size="small">已通过</el-tag>
            <el-tag v-else-if="row.status === 'INGESTED'" type="info" size="small">已入库</el-tag>
            <el-tag v-else-if="row.status === 'REJECTED'" type="danger" size="small">已驳回</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200">
          <template #default="{ row }">
            <el-button v-if="row.status === 'PENDING'" type="success" size="small" @click="handleApprove(row.id)">通过</el-button>
            <el-button v-if="row.status === 'PENDING'" type="danger" size="small" @click="handleReject(row.id)">驳回</el-button>
            <el-button v-if="row.status === 'APPROVED'" type="primary" size="small" @click="handleIngest(row.id)">入库</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 失败问题 Top N -->
    <el-card>
      <template #header><span>低置信度问题 Top 10</span></template>
      <el-table :data="failedQuestions" stripe>
        <el-table-column prop="askRecordId" label="ID" width="60" />
        <el-table-column prop="question" label="问题" min-width="300" show-overflow-tooltip />
        <el-table-column prop="category" label="分类" width="100" />
        <el-table-column prop="confidenceScore" label="置信度" width="100" />
        <el-table-column prop="createdAt" label="时间" width="180" />
      </el-table>
    </el-card>
  </div>
</template>
