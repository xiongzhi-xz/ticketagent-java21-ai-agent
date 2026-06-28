<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { streamAsk } from '../api/ask'
import { getHistory } from '../api/ask'

const question = ref('')
const answer = ref('')
const streaming = ref(false)
const history = ref([])
const category = ref('')
const status = ref('')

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
        // 逐块追加答复
        if (chunk.content) {
          answer.value += chunk.content
        }
        if (chunk.category) {
          category.value = chunk.category
        }
        if (chunk.status) {
          status.value = chunk.status
        }
      },
      () => {
        streaming.value = false
        if (status.value === 'HANDOFF_REQUESTED') {
          ElMessage.warning('置信度较低，已转人工处理')
        }
        loadHistory()
      }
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
  <div style="max-width:800px;margin:0 auto;padding:20px">
    <h2>智能提问</h2>

    <el-input
      v-model="question"
      type="textarea"
      :rows="3"
      placeholder="请输入您的问题，例如：退款多久到账？"
      :disabled="streaming"
    />
    <div style="margin-top:12px;text-align:right">
      <el-button type="primary" :loading="streaming" @click="handleAsk">提问</el-button>
    </div>

    <el-card v-if="answer || streaming" style="margin-top:20px">
      <template #header>
        <div style="display:flex;justify-content:space-between;align-items:center">
          <span>AI 答复</span>
          <el-tag v-if="category" size="small">{{ category }}</el-tag>
          <el-tag v-if="status === 'HANDOFF_REQUESTED'" type="warning" size="small">已转人工</el-tag>
          <el-tag v-else-if="status === 'ANSWERED_BY_AI'" type="success" size="small">AI 直接答复</el-tag>
        </div>
      </template>
      <div style="white-space:pre-wrap;line-height:1.8">{{ answer }}<span v-if="streaming" class="blink">▊</span></div>
    </el-card>

    <div style="margin-top:30px">
      <h3>提问历史</h3>
      <el-table :data="history" stripe style="width:100%">
        <el-table-column prop="question" label="问题" min-width="200" />
        <el-table-column prop="category" label="分类" width="100" />
        <el-table-column prop="status" label="状态" width="150">
          <template #default="{ row }">
            <el-tag v-if="row.status === 'ANSWERED_BY_AI'" type="success" size="small">AI 答复</el-tag>
            <el-tag v-else-if="row.status === 'HANDOFF_REQUESTED'" type="warning" size="small">转人工</el-tag>
            <el-tag v-else-if="row.status === 'HUMAN_RESOLVED'" type="info" size="small">人工已解决</el-tag>
            <el-tag v-else size="small">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="时间" width="180" />
      </el-table>
    </div>
  </div>
</template>

<style scoped>
.blink {
  animation: blink 1s step-end infinite;
}
@keyframes blink {
  50% { opacity: 0; }
}
</style>
