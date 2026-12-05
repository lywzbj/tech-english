<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import ExamResultPanel from '@/components/exam/ExamResultPanel.vue'
import { examsApi } from '@/api'
import { errorMessage } from '@/utils/error'
import type { ExamSubmitResponse } from '@/types/api'

/** 历史作答成绩：详情接口与交卷返回同一形状，直接复用结算面板。 */
const route = useRoute()
const router = useRouter()
const attemptId = computed(() => Number(route.params.attemptId))

const result = ref<ExamSubmitResponse | null>(null)
const loading = ref(true)
const errorText = ref('')

async function load() {
  loading.value = true
  errorText.value = ''
  try {
    result.value = await examsApi.attemptDetail(attemptId.value)
  } catch (err) {
    errorText.value = errorMessage(err, '加载成绩失败')
    result.value = null
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page attempt-result-page">
    <div class="topbar">
      <button type="button" class="back-link" @click="router.back()">← 返回</button>
    </div>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="8" />
    </div>
    <div v-else-if="errorText || !result" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ errorText || '成绩不存在' }}</strong>
      <el-button @click="router.push('/exams')">回试卷列表</el-button>
    </div>

    <ExamResultPanel v-else :result="result">
      <div class="result-actions">
        <el-button @click="router.push('/exams')">试卷列表</el-button>
        <el-button v-if="result" type="primary" @click="router.push(`/exams/${result.paperId}`)">
          回到试卷
        </el-button>
      </div>
    </ExamResultPanel>
  </div>
</template>

<style scoped>
.attempt-result-page {
  max-width: 920px;
  margin: 0 auto;
}

.topbar {
  margin-bottom: 14px;
}

.back-link {
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--muted);
  font-size: 11px;
  cursor: pointer;
}

.back-link:hover {
  color: var(--green);
}

.result-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 16px;
}
</style>
