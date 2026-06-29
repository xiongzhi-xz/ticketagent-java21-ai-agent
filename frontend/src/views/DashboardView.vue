<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Check, Close, DataAnalysis, RefreshRight, UploadFilled, Warning } from '@element-plus/icons-vue'
import { getCandidates, getDashboard, getFailedQuestions, ingestCandidate, reviewCandidate } from '../api/admin'

const candidates = ref([])
const dashboard = ref(null)
const failedQuestions = ref([])
const candidateFilter = ref('PENDING')

const candidateFilters = [
  ['PENDING', '待审核'],
  ['APPROVED', '已通过'],
  ['INGESTED', '已入库'],
  ['REJECTED', '已驳回'],
]

const metrics = computed(() => [
  ['提问总数', dashboard.value?.totalQuestions ?? 0],
  ['RAG 命中率', `${dashboard.value?.ragHitRate ?? 0}%`],
  ['转人工率', `${dashboard.value?.handoffRate ?? 0}%`],
  ['待处理工单', dashboard.value?.openTickets ?? 0],
  ['待审核候选', dashboard.value?.pendingCandidates ?? 0],
  ['Token 消耗', dashboard.value?.totalTokenUsed ?? 0],
])

function candidateStatusLabel(status) {
  return Object.fromEntries(candidateFilters)[status] || status
}

function candidateStatusType(status) {
  const map = {
    PENDING: 'warning',
    APPROVED: 'success',
    INGESTED: 'info',
    REJECTED: 'danger',
  }
  return map[status] || ''
}

async function loadCandidates() {
  try {
    candidates.value = await getCandidates(candidateFilter.value)
  } catch {
    // handled
  }
}

async function loadDashboard() {
  try {
    dashboard.value = await getDashboard()
  } catch {
    // handled
  }
}

async function loadFailedQuestions() {
  try {
    failedQuestions.value = await getFailedQuestions(10)
  } catch {
    // handled
  }
}

async function refreshAll() {
  await Promise.all([loadDashboard(), loadCandidates(), loadFailedQuestions()])
}

async function handleApprove(id) {
  await reviewCandidate(id, 'APPROVE')
  ElMessage.success('审核通过')
  refreshAll()
}

async function handleReject(id) {
  await reviewCandidate(id, 'REJECT')
  ElMessage.info('已驳回')
  loadCandidates()
}

async function handleIngest(id) {
  await ingestCandidate(id)
  ElMessage.success('入库完成')
  refreshAll()
}

onMounted(() => {
  refreshAll()
})
</script>

<template>
  <div class="page-grid">
    <section class="metric-grid dashboard-metrics">
      <article v-for="[label, value] in metrics" :key="label" class="metric-card">
        <p class="metric-label">{{ label }}</p>
        <p class="metric-value">{{ value }}</p>
      </article>
    </section>

    <section class="content-grid">
      <div class="panel panel-pad">
        <div class="toolbar">
          <div>
            <p class="section-kicker">Knowledge review</p>
            <h2 class="section-title">知识候选审核</h2>
            <p class="section-copy">坐席解决的问题在这里变成可审核、可入库的知识。</p>
          </div>
          <el-button :icon="RefreshRight" plain @click="refreshAll">刷新</el-button>
        </div>

        <div class="filter-row">
          <el-radio-group v-model="candidateFilter" @change="loadCandidates">
            <el-radio-button v-for="[value, label] in candidateFilters" :key="value" :value="value">{{ label }}</el-radio-button>
          </el-radio-group>
        </div>

        <el-table :data="candidates" stripe>
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="ticketId" label="工单" width="80" />
          <el-table-column prop="question" label="问题" min-width="240" show-overflow-tooltip />
          <el-table-column prop="status" label="状态" width="110">
            <template #default="{ row }">
              <el-tag :type="candidateStatusType(row.status)" size="small">{{ candidateStatusLabel(row.status) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="210">
            <template #default="{ row }">
              <div class="button-row">
                <el-button v-if="row.status === 'PENDING'" :icon="Check" type="success" size="small" @click="handleApprove(row.id)">通过</el-button>
                <el-button v-if="row.status === 'PENDING'" :icon="Close" type="danger" size="small" @click="handleReject(row.id)">驳回</el-button>
                <el-button v-if="row.status === 'APPROVED'" :icon="UploadFilled" type="primary" size="small" @click="handleIngest(row.id)">入库</el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </div>

      <aside class="panel panel-pad">
        <p class="section-kicker">Operations</p>
        <h2 class="section-title">闭环观测</h2>
        <p class="section-copy">看板关注的不只是回答数量，而是命中率、转人工率和知识回流。</p>
        <ul class="timeline-list">
          <li>
            <el-icon><DataAnalysis /></el-icon>
            <strong>命中率</strong>
            <span>用于判断知识库覆盖和检索策略是否稳定。</span>
          </li>
          <li>
            <el-icon><Warning /></el-icon>
            <strong>低置信度</strong>
            <span>把失败样本沉淀到运营和知识审核流程里。</span>
          </li>
          <li>
            <el-icon><UploadFilled /></el-icon>
            <strong>入库回归</strong>
            <span>审核通过后重新切片、Embedding 并写入 pgvector。</span>
          </li>
        </ul>
      </aside>
    </section>

    <section class="panel table-panel">
      <div class="panel-pad">
        <p class="section-kicker">Failed questions</p>
        <h2 class="section-title">低置信度问题 Top 10</h2>
      </div>
      <el-table :data="failedQuestions" stripe>
        <el-table-column prop="askRecordId" label="ID" width="70" />
        <el-table-column prop="question" label="问题" min-width="320" show-overflow-tooltip />
        <el-table-column prop="category" label="分类" width="110" />
        <el-table-column prop="confidenceScore" label="置信度" width="110" />
        <el-table-column prop="createdAt" label="时间" width="180" />
      </el-table>
    </section>
  </div>
</template>
