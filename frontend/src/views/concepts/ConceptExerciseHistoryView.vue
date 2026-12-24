<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { ArrowLeft, ArrowRight } from '@element-plus/icons-vue'
import { conceptExerciseApi } from '@/api'
import { errorMessage } from '@/utils/error'
import type { ConceptExerciseAttemptHistory } from '@/types/api'

const route = useRoute()
const router = useRouter()

const setId = computed(() => Number(route.params.setId))
const history = ref<ConceptExerciseAttemptHistory | null>(null)
const loading = ref(true)
const error = ref('')

const latestPercent = computed(() => history.value?.attempts[0]?.percent ?? 0)
const draftAnsweredCount = computed(() => history.value?.draft?.answers.length ?? 0)

function fmtDate(value: string): string {
  return dayjs(value).format('YYYY-MM-DD HH:mm')
}

async function load() {
  if (!Number.isFinite(setId.value)) {
    error.value = '练习不存在'
    loading.value = false
    return
  }
  loading.value = true
  error.value = ''
  try {
    history.value = await conceptExerciseApi.history(setId.value)
  } catch (err) {
    error.value = errorMessage(err, '加载做题记录失败')
    history.value = null
  } finally {
    loading.value = false
  }
}

function backToSetup() {
  if (!history.value) return
  router.push({ name: 'concept-practice', params: { id: history.value.conceptNodeId } })
}

function openPractice() {
  router.push({ name: 'concept-exercise', params: { setId: setId.value } })
}

function openAttempt(attemptId: number) {
  router.push({
    name: 'concept-exercise-attempt',
    params: { setId: setId.value, attemptId },
  })
}

onMounted(load)
</script>

<template>
  <div class="page concept-history-page">
    <div class="history-topbar">
      <button type="button" class="back-link" @click="backToSetup">
        <el-icon><ArrowLeft /></el-icon>
        返回难度选择
      </button>
    </div>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="7" />
    </div>

    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <div class="error-actions">
        <el-button @click="load">重试</el-button>
        <el-button text @click="router.push({ name: 'concepts' })">返回概念知识</el-button>
      </div>
    </div>

    <template v-else-if="history">
      <header class="history-head card">
        <div class="history-copy">
          <div class="history-tags">
            <span class="pill green">{{ history.difficultyLabel }}</span>
            <span class="pill">{{ history.totalQuestions }} 题 · {{ history.maxScore }} 分</span>
          </div>
          <h1>{{ history.conceptName }}</h1>
          <p>每次交卷都会保存逐题作答与解析，可随时回看。</p>
        </div>
        <div class="history-summary">
          <span>最近正确率</span>
          <strong>{{ latestPercent }}<small>%</small></strong>
        </div>
      </header>

      <div v-if="history.draft" class="card draft-card">
        <div class="draft-copy">
          <div class="history-tags">
            <span class="pill amber">未交卷</span>
            <span class="pill">{{ draftAnsweredCount }} / {{ history.totalQuestions }} 已作答</span>
          </div>
          <strong>上次作答尚未交卷</strong>
          <p>
            已自动保存于 {{ fmtDate(history.draft.updatedAt) }}；继续作答会恢复已填答案和上次停留的题号。
          </p>
        </div>
        <el-button type="primary" @click="openPractice">继续作答</el-button>
      </div>

      <div v-if="history.attempts.length === 0" class="card empty-history">
        <strong>{{ history.draft ? '还没有交卷记录' : '还没有做题记录' }}</strong>
        <p>完成并交卷一次后，这里会保留每次的得分和逐题对错。</p>
        <el-button type="primary" @click="openPractice">
          {{ history.draft ? '继续作答' : '开始练习' }}
        </el-button>
      </div>

      <div v-else class="attempt-list">
        <button
          v-for="(attempt, index) in history.attempts"
          :key="attempt.id"
          type="button"
          class="attempt-row card"
          @click="openAttempt(attempt.id)"
        >
          <span class="attempt-index">第 {{ history.attempts.length - index }} 次</span>
          <span class="attempt-main">
            <strong>{{ attempt.score }} / {{ attempt.maxScore }} 分</strong>
            <span>{{ attempt.correctQuestions }} / {{ attempt.totalQuestions }} 题正确 · {{ fmtDate(attempt.submittedAt) }}</span>
          </span>
          <span class="attempt-percent" :class="{ weak: attempt.percent < 60 }">{{ attempt.percent }}%</span>
          <el-icon class="attempt-arrow"><ArrowRight /></el-icon>
        </button>
      </div>

      <div class="history-actions">
        <el-button @click="openPractice">继续练习这套题</el-button>
      </div>
    </template>
  </div>
</template>

<style scoped>
.concept-history-page {
  max-width: 880px;
  margin: 0 auto;
}

.history-topbar {
  margin-bottom: 14px;
}

.back-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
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

.error-actions {
  display: flex;
  gap: 8px;
}

.history-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  padding: 22px 24px;
}

.history-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin-bottom: 10px;
}

.history-copy h1 {
  font-family: var(--font-reading);
  font-size: clamp(26px, 3.4vw, 38px);
  font-weight: 500;
  letter-spacing: -0.03em;
}

.history-copy p {
  margin-top: 7px;
  color: var(--muted);
  font-size: 12.5px;
  line-height: 1.7;
}

.history-summary {
  flex: 0 0 auto;
  padding: 12px 18px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--surface-2);
  text-align: center;
}

.history-summary span {
  display: block;
  color: var(--muted);
  font-size: 11px;
}

.history-summary strong {
  display: block;
  margin-top: 2px;
  color: var(--green);
  font-family: var(--font-reading);
  font-size: 30px;
  font-weight: 600;
  letter-spacing: -0.03em;
  line-height: 1;
}

.history-summary small {
  color: var(--muted);
  font-size: 13px;
}

.draft-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  margin-top: 16px;
  padding: 18px 22px;
  border-color: var(--amber-line);
  background: var(--amber-soft);
}

.draft-copy {
  display: grid;
  gap: 6px;
  min-width: 0;
}

.draft-copy .history-tags {
  margin-bottom: 0;
}

.draft-copy strong {
  font-size: 14px;
}

.draft-copy p {
  color: var(--muted);
  font-size: 11.5px;
  line-height: 1.7;
}

.empty-history {
  display: grid;
  justify-items: start;
  gap: 8px;
  padding: 26px 24px;
}

.empty-history strong {
  font-size: 14px;
}

.empty-history p {
  color: var(--muted);
  font-size: 11px;
  line-height: 1.7;
}

.attempt-list {
  display: grid;
  gap: 9px;
  margin-top: 16px;
}

.attempt-row {
  display: flex;
  align-items: center;
  gap: 16px;
  width: 100%;
  padding: 14px 18px;
  border: 1px solid var(--line);
  background: var(--surface);
  color: var(--ink);
  text-align: left;
  cursor: pointer;
  transition: border-color 0.15s ease, transform 0.15s ease, box-shadow 0.15s ease;
}

.attempt-row:hover {
  border-color: var(--green-2);
  box-shadow: var(--shadow-sm);
  transform: translateY(-1px);
}

.attempt-index {
  flex: 0 0 auto;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 11px;
}

.attempt-main {
  display: grid;
  gap: 3px;
  min-width: 0;
}

.attempt-main strong {
  font-size: 14.5px;
}

.attempt-main span {
  color: var(--muted);
  font-size: 11.5px;
  line-height: 1.6;
}

.attempt-percent {
  margin-left: auto;
  color: var(--green);
  font-family: var(--font-reading);
  font-size: 24px;
  font-weight: 600;
  letter-spacing: -0.02em;
}

.attempt-percent.weak {
  color: var(--amber-text);
}

.attempt-arrow {
  color: var(--faint);
}

.history-actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 18px;
}

@media (max-width: 720px) {
  .history-head {
    align-items: flex-start;
    flex-direction: column;
  }

  .history-summary {
    text-align: left;
  }

  .attempt-row {
    align-items: flex-start;
    flex-wrap: wrap;
  }

  .attempt-percent {
    margin-left: 0;
  }

  .draft-card {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
