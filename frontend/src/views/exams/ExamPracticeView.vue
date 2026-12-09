<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import QuestionChoice from '@/components/question/QuestionChoice.vue'
import QuestionComposite from '@/components/question/QuestionComposite.vue'
import QuestionOpen from '@/components/question/QuestionOpen.vue'
import ExamResultPanel from '@/components/exam/ExamResultPanel.vue'
import WordCollectToolbar from '@/components/common/WordCollectToolbar.vue'
import { examsApi } from '@/api'
import { errorMessage } from '@/utils/error'
import { examTypeLabel, fmtClock, isChoiceType, isCompositeType } from '@/utils/exam'
import type { ExamStartQuestion, ExamStartResponse, ExamSubmitResponse } from '@/types/api'

const route = useRoute()
const router = useRouter()

const paperId = computed(() => Number(route.params.id))
const started = ref<ExamStartResponse | null>(null)
const loading = ref(true)
const errorText = ref('')
const submitting = ref(false)
const autoSubmitted = ref(false)
const result = ref<ExamSubmitResponse | null>(null)
const focusIndex = ref(0)
const answers = reactive<Record<number, string>>({})
/** 题干/材料/选项里的选词收生词：只收词，不查词、不展示释义。 */
const pageRoot = ref<HTMLElement | null>(null)
const vocabSource = computed(() => (started.value?.paperName ?? '').slice(0, 120))

/* ---- 倒计时：以服务端 deadline 为准，本地每秒刷新，归零自动交卷 ---- */
const remainingSeconds = ref(0)
let ticker: ReturnType<typeof setInterval> | null = null

const countdownClass = computed(() => {
  if (remainingSeconds.value <= 60) return 'urgent'
  if (remainingSeconds.value <= 5 * 60) return 'warn'
  return ''
})
const answeredCount = computed(() =>
  started.value ? started.value.questions.filter((q) => (answers[q.id] ?? '').trim()).length : 0,
)
const allAnswered = computed(
  () => Boolean(started.value) && answeredCount.value === started.value?.questions.length,
)

function stopTicker() {
  if (ticker) {
    clearInterval(ticker)
    ticker = null
  }
}

function startTicker() {
  stopTicker()
  if (!started.value) return
  const deadline = new Date(started.value.deadline).getTime()
  const tick = () => {
    remainingSeconds.value = Math.max(0, Math.round((deadline - Date.now()) / 1000))
    if (remainingSeconds.value <= 0) {
      stopTicker()
      if (!result.value && !submitting.value) {
        autoSubmitted.value = true
        ElMessage.warning('答题时间已用完，自动交卷')
        void submit()
      }
    }
  }
  tick()
  ticker = setInterval(tick, 1000)
}

async function begin() {
  loading.value = true
  errorText.value = ''
  result.value = null
  autoSubmitted.value = false
  focusIndex.value = 0
  stopTicker()
  Object.keys(answers).forEach((key) => delete answers[Number(key)])
  try {
    started.value = await examsApi.start(paperId.value)
    started.value.questions.forEach((question) => {
      answers[question.id] = ''
    })
    startTicker()
  } catch (err) {
    errorText.value = errorMessage(err, '开始作答失败')
    started.value = null
  } finally {
    loading.value = false
  }
}

async function submit() {
  if (!started.value || submitting.value) return
  if (!allAnswered.value && !autoSubmitted.value) {
    ElMessage.warning(`还有 ${started.value.questions.length - answeredCount.value} 题未作答`)
    return
  }
  submitting.value = true
  stopTicker()
  try {
    const body = started.value.questions.map((question) => ({
      questionId: question.id,
      answer: (answers[question.id] ?? '').trim(),
    }))
    result.value = await examsApi.submit(started.value.attemptId, body)
  } catch (err) {
    ElMessage.error(errorMessage(err, '提交失败'))
    startTicker() // 时间还没走完的话允许继续作答
  } finally {
    submitting.value = false
  }
}

const currentQuestion = computed<ExamStartQuestion | null>(
  () => started.value?.questions[focusIndex.value] ?? null,
)

function step(delta: number) {
  if (!started.value) return
  const next = focusIndex.value + delta
  if (next >= 0 && next < started.value.questions.length) focusIndex.value = next
}

/** WRITING 需要更长的输入空间，其他主观题保持默认。 */
function answerMaxlength(type: string): number {
  if (type === 'WRITING') return 5000
  if (type === 'FILL_BLANK') return 200
  return 500
}

function answerPlaceholder(type: string): string {
  if (type === 'WRITING') return '写下你的作文（英文）…'
  if (type === 'FILL_BLANK') return '填入空格的内容…'
  return '用英语写出你的答案…'
}

watch(paperId, (id) => {
  if (id) void begin()
}, { immediate: true })

onBeforeUnmount(stopTicker)
</script>

<template>
  <div ref="pageRoot" class="page practice-page">
    <div class="practice-topbar">
      <button type="button" class="back-link" @click="router.push(`/exams/${paperId}`)">
        ← 返回试卷
      </button>
    </div>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="8" />
    </div>
    <div v-else-if="errorText" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ errorText }}</strong>
      <div class="error-actions">
        <el-button @click="begin">重试</el-button>
        <el-button text @click="router.push('/exams')">回试卷列表</el-button>
      </div>
    </div>

    <template v-else-if="started">
      <header class="practice-head card">
        <div>
          <div class="practice-tags">
            <span class="pill green">{{ started.tagLabel }}</span>
            <span class="pill amber">{{ started.questions.length }} 题 · {{ started.totalScore }} 分</span>
          </div>
          <h1>{{ started.paperName }}</h1>
          <p v-if="autoSubmitted" class="overtime-note">超时自动交卷，本题卷按已提交内容判分。</p>
        </div>
        <div class="countdown" :class="result ? '' : countdownClass">
          <span>{{ result ? '本次用时' : '剩余时间' }}</span>
          <strong>{{ result?.elapsedSeconds != null ? fmtClock(result.elapsedSeconds) : fmtClock(remainingSeconds) }}</strong>
        </div>
      </header>

      <ExamResultPanel v-if="result" :result="result">
        <div class="result-actions">
          <el-button @click="router.push(`/exams/${paperId}`)">返回试卷</el-button>
          <el-button @click="router.push(`/exams`)">试卷列表</el-button>
          <el-button type="primary" @click="begin">再考一次</el-button>
        </div>
      </ExamResultPanel>

      <template v-else>
        <div class="focus-bar card">
          <div class="answered-chip">{{ answeredCount }} / {{ started.questions.length }} 已作答</div>
          <div class="focus-nav">
            <el-button plain size="small" :disabled="focusIndex === 0" @click="step(-1)">上一题</el-button>
            <span>第 {{ focusIndex + 1 }} 题 · 共 {{ started.questions.length }} 题</span>
            <el-button
              plain
              size="small"
              :disabled="focusIndex >= started.questions.length - 1"
              @click="step(1)"
            >
              下一题
            </el-button>
          </div>
        </div>

        <div v-if="currentQuestion" class="focus-question card">
          <QuestionComposite
            v-if="isCompositeType(currentQuestion.type)"
            :index="focusIndex + 1"
            :prompt="currentQuestion.prompt"
            :material="currentQuestion.material || ''"
            :sub-questions="currentQuestion.subQuestions || []"
            v-model="answers[currentQuestion.id]"
          >
            <template #meta>
              <span class="pill">{{ examTypeLabel(currentQuestion.type) }}</span>
              <span class="pill green">{{ currentQuestion.score }} 分</span>
              <span class="pill amber">{{ currentQuestion.subQuestions?.length || 0 }} 个小题</span>
            </template>
          </QuestionComposite>
          <QuestionChoice
            v-else-if="isChoiceType(currentQuestion.type)"
            :index="focusIndex + 1"
            :prompt="currentQuestion.prompt"
            :options="currentQuestion.options"
            v-model="answers[currentQuestion.id]"
          >
            <template #meta>
              <span class="pill">{{ examTypeLabel(currentQuestion.type) }}</span>
              <span class="pill green">{{ currentQuestion.score }} 分</span>
            </template>
          </QuestionChoice>
          <QuestionOpen
            v-else
            :index="focusIndex + 1"
            :prompt="currentQuestion.prompt"
            v-model="answers[currentQuestion.id]"
            :placeholder="answerPlaceholder(currentQuestion.type)"
            :maxlength="answerMaxlength(currentQuestion.type)"
          >
            <template #meta>
              <span class="pill">{{ examTypeLabel(currentQuestion.type) }}</span>
              <span class="pill green">{{ currentQuestion.score }} 分</span>
            </template>
          </QuestionOpen>
        </div>

        <div class="question-map card">
          <button
            v-for="(question, i) in started.questions"
            :key="question.id"
            type="button"
            class="map-dot"
            :class="{ answered: (answers[question.id] ?? '').trim(), active: i === focusIndex }"
            :title="`第 ${i + 1} 题`"
            @click="focusIndex = i"
          >
            {{ i + 1 }}
          </button>
        </div>

        <div class="submit-bar">
          <div>
            <strong>{{ allAnswered ? '可以交卷了' : '还有题目未作答' }}</strong>
            <span>倒计时归零会自动交卷；写作题由 AI 评分，可能要多等几秒。</span>
          </div>
          <el-button type="primary" size="large" :loading="submitting" @click="submit">
            交卷
          </el-button>
        </div>
      </template>
    </template>

    <WordCollectToolbar :root="pageRoot" origin="exam-practice" :source-doc="vocabSource" />
  </div>
</template>

<style scoped>
.practice-page {
  max-width: 920px;
  margin: 0 auto;
}

.practice-topbar {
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

.error-actions {
  display: flex;
  gap: 8px;
}

.practice-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  padding: 20px 24px;
  margin-bottom: 16px;
}

.practice-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin-bottom: 10px;
}

.practice-head h1 {
  font-family: var(--font-reading);
  font-size: clamp(24px, 3vw, 32px);
  font-weight: 500;
  letter-spacing: -0.03em;
}

.overtime-note {
  margin-top: 6px;
  color: var(--rose);
  font-size: 11px;
}

.countdown {
  flex: 0 0 auto;
  padding: 14px 20px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--surface-2);
  text-align: center;
}

.countdown span {
  display: block;
  color: var(--muted);
  font-size: 10px;
}

.countdown strong {
  display: block;
  margin-top: 2px;
  font-family: var(--font-mono);
  font-size: 26px;
  letter-spacing: 0.02em;
}

.countdown.warn strong {
  color: var(--amber-text, #b45309);
}

.countdown.urgent {
  border-color: var(--rose-line, #fecdd3);
}

.countdown.urgent strong {
  color: var(--rose);
}

.focus-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding: 12px 16px;
}

.answered-chip,
.focus-nav span {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 10px;
}

.focus-nav {
  display: flex;
  align-items: center;
  gap: 12px;
}

.focus-question {
  margin-top: 12px;
  padding: 22px 24px;
}

.question-map {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin-top: 12px;
  padding: 14px 16px;
}

.map-dot {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--surface-2);
  color: var(--muted);
  font-family: var(--font-mono);
  font-size: 10px;
  cursor: pointer;
  transition: 150ms ease;
}

.map-dot.answered {
  border-color: var(--green-line);
  background: var(--green-soft);
  color: var(--green);
}

.map-dot.active {
  outline: 2px solid var(--green);
  outline-offset: 1px;
}

.submit-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  margin-top: 18px;
  padding: 18px 22px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface);
}

.submit-bar strong {
  display: block;
  font-size: 12px;
}

.submit-bar span {
  display: block;
  margin-top: 2px;
  color: var(--faint);
  font-size: 10px;
}

.result-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 16px;
}

@media (max-width: 720px) {
  .practice-head {
    flex-direction: column;
    align-items: flex-start;
  }

  .submit-bar {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
