<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ChatDotRound, Promotion, RefreshRight, Warning } from '@element-plus/icons-vue'
import { getHistory, streamAsk } from '../api/ask'

const question = ref('')
const answer = ref('')
const streaming = ref(false)
const history = ref([])
const category = ref('')
const status = ref('')

const sampleQuestions = ['退款多久到账？', '发票信息怎么修改？', '海外订单能保修吗？']

const answeredCount = computed(() => history.value.filter((item) => item.status === 'ANSWERED_BY_AI').length)
const handoffCount = computed(() => history.value.filter((item) => item.status === 'HANDOFF_REQUESTED').length)

function statusLabel(value) {
  const map = {
    ANSWERED_BY_AI: 'AI 直接答复',
    HANDOFF_REQUESTED: '已转人工',
    HUMAN_RESOLVED: '人工已解决',
  }
  return map[value] || value
}

function statusType(value) {
  const map = {
    ANSWERED_BY_AI: 'success',
    HANDOFF_REQUESTED: 'warning',
    HUMAN_RESOLVED: 'info',
  }
  return map[value] || ''
}

function applySample(sample) {
  question.value = sample
}

async function handleAsk() {
  if (!question.value.trim()) return
  answer.value = ''
  streaming.value = true
  status.value = ''
  category.value = ''

  try {
    await streamAsk(
      question.value,
      (chunk) => {
        if (chunk.content) answer.value += chunk.content
        if (chunk.category) category.value = chunk.category
        if (chunk.status) status.value = chunk.status
      },
      () => {
        streaming.value = false
        if (status.value === 'HANDOFF_REQUESTED') {
          ElMessage.warning('置信度较低，已转人工处理')
        }
        loadHistory()
      },
    )
  } catch (e) {
    streaming.value = false
    ElMessage.error('提问失败：' + e.message)
  }
}

async function loadHistory() {
  try {
    history.value = await getHistory()
  } catch {
    // ignore
  }
}

onMounted(() => {
  loadHistory()
})
</script>

<template>
  <div class="page-grid">
    <section class="metric-grid">
      <article class="metric-card">
        <p class="metric-label">历史提问</p>
        <p class="metric-value">{{ history.length }}</p>
      </article>
      <article class="metric-card">
        <p class="metric-label">AI 直接答复</p>
        <p class="metric-value">{{ answeredCount }}</p>
      </article>
      <article class="metric-card">
        <p class="metric-label">转人工</p>
        <p class="metric-value">{{ handoffCount }}</p>
      </article>
      <article class="metric-card">
        <p class="metric-label">当前分类</p>
        <p class="metric-value">{{ category || '-' }}</p>
      </article>
    </section>

    <section class="content-grid">
      <div class="panel panel-pad">
        <div class="toolbar">
          <div>
            <p class="section-kicker">Ask console</p>
            <h2 class="section-title">用户问题入口</h2>
            <p class="section-copy">提交后先走分类、检索和 RAG 答复；置信度不足会进入工单链路。</p>
          </div>
          <el-button :icon="RefreshRight" plain @click="loadHistory">刷新历史</el-button>
        </div>

        <div class="ask-composer">
          <el-input
            v-model="question"
            type="textarea"
            :rows="5"
            placeholder="请输入用户问题，例如：退款多久到账？"
            :disabled="streaming"
          />
          <div class="toolbar">
            <div class="button-row">
              <el-button v-for="sample in sampleQuestions" :key="sample" plain @click="applySample(sample)">
                {{ sample }}
              </el-button>
            </div>
            <el-button type="primary" :icon="Promotion" :loading="streaming" @click="handleAsk">提交提问</el-button>
          </div>
        </div>

        <el-card v-if="answer || streaming" class="answer-card" shadow="never">
          <template #header>
            <div class="answer-head">
              <span>AI 答复</span>
              <div class="button-row">
                <el-tag v-if="category" size="small">{{ category }}</el-tag>
                <el-tag v-if="status" :type="statusType(status)" size="small">{{ statusLabel(status) }}</el-tag>
              </div>
            </div>
          </template>
          <div class="answer-body">{{ answer }}<span v-if="streaming" class="blink">▊</span></div>
        </el-card>
      </div>

      <aside class="panel panel-pad">
        <p class="section-kicker">Confidence gate</p>
        <h2 class="section-title">三票否决</h2>
        <p class="section-copy">任一条件失败就转人工，避免模型在不确定时硬答。</p>
        <ul class="helper-list">
          <li>
            <el-icon><ChatDotRound /></el-icon>
            <strong>向量相似度</strong>
            <span>最高相似度低于阈值时，不直接给最终答复。</span>
          </li>
          <li>
            <el-icon><Warning /></el-icon>
            <strong>引用片段</strong>
            <span>没有可追溯引用时，进入人工工单。</span>
          </li>
          <li>
            <el-icon><Promotion /></el-icon>
            <strong>LLM 自评</strong>
            <span>模型自评 low 时，触发人工兜底。</span>
          </li>
        </ul>
      </aside>
    </section>

    <section class="panel table-panel">
      <div class="panel-pad toolbar">
        <div>
          <p class="section-kicker">Ask history</p>
          <h2 class="section-title">提问记录</h2>
        </div>
      </div>
      <el-table :data="history" stripe>
        <el-table-column prop="question" label="问题" min-width="240" />
        <el-table-column prop="category" label="分类" width="110" />
        <el-table-column prop="status" label="状态" width="140">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" size="small">{{ statusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="时间" width="180" />
      </el-table>
    </section>
  </div>
</template>
