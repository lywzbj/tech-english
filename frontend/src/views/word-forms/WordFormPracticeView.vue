<script setup lang="ts">
import { computed, nextTick, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { InputInstance } from 'element-plus'
import { ArrowRight } from '@element-plus/icons-vue'
import QuestionChoice from '@/components/question/QuestionChoice.vue'
import QuestionFeedback from '@/components/question/QuestionFeedback.vue'
import WordFormResult from '@/components/wordform/WordFormResult.vue'
import { wordFormApi } from '@/api'
import { errorMessage } from '@/utils/error'
import type {
  WordFormAnswerResponse,
  WordFormQuestion,
  WordFormSessionDetail,
  WordFormSessionResult,
  WordFormStartRequest,
} from '@/types/api'

const route = useRoute()
const router = useRouter()

const sessionId = computed(() => Number(route.params.sessionId))
const session = ref<WordFormSessionDetail | null>(null)
const loading = ref(true)
const error = ref('')
const index = ref(0)
const draft = ref('')
const submitting = ref(false)
const finishing = ref(false)
const replaying = ref(false)
const result = ref<WordFormSessionResult | null>(null)
const inputRef = ref<InputInstance>()
const nextButton = ref<HTMLButtonElement | null>(null)

const currentQuestion = computed<WordFormQuestion | null>(
  () => session.value?.questions[index.value] ?? null,
)
const allAnswered = computed(
  () => Boolean(session.value) && session.value!.answeredCount >= session.value!.totalQuestions,
)
const progressPercent = computed(() => {
  if (!session.value || session.value.totalQuestions === 0) return 0
  return Math.round((session.value.answeredCount / session.value.totalQuestions) * 100)
})
const wrongCount = computed(
  () => result.value?.results.filter((item) => !item.correct).length ?? 0,
)

async function load() {
  if (!Number.isFinite(sessionId.value)) {
    error.value = '练习不存在'
    loading.value = false
    return
  }
  loading.value = true
  error.value = ''
  result.value = null
  try {
    const detail = await wordFormApi.session(sessionId.value)
    session.value = detail
    if (detail.finished) {
      result.value = await wordFormApi.finish(sessionId.value)
      return
    }
    const firstUnanswered = detail.questions.findIndex((question) => !question.answered)
    index.value = firstUnanswered >= 0 ? firstUnanswered : detail.questions.length - 1
    draft.value =
      currentQuestion.value?.answered && currentQuestion.value.options.length
        ? currentQuestion.value.yourAnswer ?? ''
        : ''
    focusAnswerArea()
  } catch (err) {
    session.value = null
    error.value = errorMessage(err, '加载练习失败')
  } finally {
    loading.value = false
  }
}

function focusAnswerArea() {
  nextTick(() => {
    const question = currentQuestion.value
    if (question && !question.answered && question.options.length === 0) {
      inputRef.value?.focus()
    } else if (question?.answered) {
      nextButton.value?.focus()
    }
  })
}

async function submitAnswer(value?: string) {
  const question = currentQuestion.value
  if (!session.value || !question || question.answered || submitting.value) return
  const answer = (value ?? draft.value).trim()
  if (question.options.length > 0 && !answer && value === undefined) {
    ElMessage.warning('请选择一个答案，或点「不会，看答案」')
    return
  }
  if (question.options.length === 0 && !answer && value === undefined) {
    ElMessage.warning('先输入答案，或点「不会，看答案」')
    return
  }

  submitting.value = true
  try {
    const response: WordFormAnswerResponse = await wordFormApi.answer(
      sessionId.value,
      question.itemId,
      answer,
    )
    applyAnswer(question, answer, response)
    if (question.options.length === 0 || value === '') draft.value = ''
    session.value.answeredCount = response.answeredCount
    session.value.correctCount = response.correctCount
    nextTick(() => nextButton.value?.focus())
  } catch (err) {
    ElMessage.error(errorMessage(err, '提交失败，请重试'))
  } finally {
    submitting.value = false
  }
}

function applyAnswer(
  question: WordFormQuestion,
  answer: string,
  response: WordFormAnswerResponse,
) {
  question.answered = true
  question.yourAnswer = answer || null
  question.correct = response.correct
  question.correctAnswer = response.correctAnswer
  question.explanation = response.explanation
  question.example = response.example
}

async function next() {
  const question = currentQuestion.value
  if (result.value || !session.value || !question?.answered) return
  if (allAnswered.value) {
    await finishSession()
    return
  }
  if (index.value < session.value.questions.length - 1) {
    index.value += 1
    const following = currentQuestion.value
    draft.value =
      following?.answered && following.options.length ? following.yourAnswer ?? '' : ''
    focusAnswerArea()
  }
}

async function finishSession() {
  if (!session.value || finishing.value) return
  finishing.value = true
  try {
    result.value = await wordFormApi.finish(sessionId.value)
  } catch (err) {
    ElMessage.error(errorMessage(err, '结算失败，请重试'))
  } finally {
    finishing.value = false
  }
}

async function again() {
  if (!session.value) return
  await startSame({
    mode: session.value.mode,
    category: session.value.category ?? null,
    level: session.value.level ?? null,
    count: session.value.totalQuestions,
  })
}

async function practiceMistakes() {
  if (!session.value) return
  await startSame({
    mode: 'MISTAKE',
    category: session.value.category ?? null,
    level: session.value.level ?? null,
    count: Math.min(20, Math.max(10, session.value.totalQuestions)),
  })
}

async function startSame(request: WordFormStartRequest) {
  if (replaying.value) return
  replaying.value = true
  try {
    const response = await wordFormApi.start(request)
    if (response.totalQuestions === 0) {
      ElMessage.warning('该范围暂无可练题目')
      return
    }
    router.replace({ name: 'word-form-practice', params: { sessionId: response.sessionId } })
  } catch (err) {
    ElMessage.error(errorMessage(err, '无法开始新一轮练习'))
  } finally {
    replaying.value = false
  }
}

async function back() {
  if (session.value && !result.value && session.value.answeredCount < session.value.totalQuestions) {
    try {
      await ElMessageBox.confirm(
        '已作答的题目和进度已经保存，可在首页「继续上次练习」中接着做。确定返回？',
        '返回词形训练',
        { confirmButtonText: '返回', cancelButtonText: '继续练习', type: 'warning' },
      )
    } catch {
      return
    }
  }
  router.push({ name: 'word-forms' })
}

function goHome() {
  router.push({ name: 'word-forms' })
}

/** Enter advances after feedback; option questions submit on Enter without a focused button. */
function onWindowKeydown(event: KeyboardEvent) {
  if (event.key !== 'Enter' || event.defaultPrevented || result.value) return
  const target = event.target as HTMLElement | null
  if (target) {
    const tag = target.tagName
    if (tag === 'BUTTON' || tag === 'A' || tag === 'TEXTAREA') return
    if (target instanceof HTMLInputElement && target.type !== 'radio') return
  }
  const question = currentQuestion.value
  if (!question) return
  if (question.answered) {
    event.preventDefault()
    void next()
  } else if (question.options.length > 0 && draft.value) {
    event.preventDefault()
    void submitAnswer()
  }
}

window.addEventListener('keydown', onWindowKeydown)
onUnmounted(() => window.removeEventListener('keydown', onWindowKeydown))

watch(
  () => route.params.sessionId,
  () => {
    if (route.name === 'word-form-practice') void load()
  },
  { immediate: true },
)
</script>

<template>
  <div class="page word-form-practice-page">
    <div class="practice-topbar">
      <button type="button" class="back-link" @click="back">← 返回词形训练</button>
    </div>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="8" />
    </div>

    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <div class="error-actions">
        <el-button @click="load">重试</el-button>
        <el-button text @click="goHome">返回词形训练</el-button>
      </div>
    </div>

    <template v-else-if="session">
      <header class="practice-head card">
        <div class="head-copy">
          <div class="practice-tags">
            <span class="pill green">{{ session.modeLabel }}</span>
            <span v-if="session.categoryLabel" class="pill">{{ session.categoryLabel }}</span>
            <span class="pill amber">{{ session.levelLabel }}</span>
            <span class="pill">{{ session.totalQuestions }} 题</span>
          </div>
          <h1>{{ session.categoryLabel || session.modeLabel }}</h1>
          <p>看清单词和变化要求，输入后按 Enter 提交；答错会立即显示规则和例句。</p>
        </div>
        <div v-if="!result" class="progress-card">
          <span>已答</span>
          <strong>{{ session.answeredCount }}<small> / {{ session.totalQuestions }}</small></strong>
          <small>正确 {{ session.correctCount }}</small>
        </div>
      </header>

      <WordFormResult v-if="result" :result="result">
        <div class="result-actions">
          <el-button :loading="replaying" @click="again">再练一轮</el-button>
          <el-button :disabled="wrongCount === 0" :loading="replaying" @click="practiceMistakes">
            练本轮错题
          </el-button>
          <el-button type="primary" @click="goHome">返回首页</el-button>
        </div>
      </WordFormResult>

      <template v-else>
        <div class="focus-bar card">
          <span class="answered-chip">第 {{ index + 1 }} / {{ session.totalQuestions }} 题</span>
          <div class="progress-track">
            <span :style="{ width: `${progressPercent}%` }" />
          </div>
          <span class="correct-chip">正确 {{ session.correctCount }}</span>
        </div>

        <div v-if="currentQuestion" class="question-card card">
          <div class="question-meta">
            <span class="pill">{{ currentQuestion.categoryLabel }}</span>
            <span class="pill amber">{{ currentQuestion.levelLabel }}</span>
          </div>
          <h2 class="question-prompt">{{ currentQuestion.prompt }}</h2>
          <p v-if="currentQuestion.hint" class="question-hint">
            提示：{{ currentQuestion.hint }}
          </p>

          <div
            v-if="currentQuestion.options.length"
            class="option-wrap"
            @keyup.enter="submitAnswer()"
          >
            <QuestionChoice
              prompt=""
              :options="currentQuestion.options"
              :model-value="draft"
              :correct-answer="
                currentQuestion.answered ? currentQuestion.correctAnswer || '' : ''
              "
              :disabled="currentQuestion.answered || submitting"
              @update:model-value="draft = $event"
            />
          </div>

          <template v-else>
            <div v-if="!currentQuestion.answered" class="answer-input">
              <el-input
                ref="inputRef"
                v-model="draft"
                size="large"
                maxlength="120"
                placeholder="输入变化后的单词…"
                :disabled="submitting"
                @keyup.enter="submitAnswer()"
              />
            </div>
            <div v-else class="your-answer" :class="{ wrong: !currentQuestion.correct }">
              <span>你的答案</span>
              <strong>{{ currentQuestion.yourAnswer || '（未作答）' }}</strong>
            </div>
          </template>

          <QuestionFeedback
            v-if="currentQuestion.answered"
            :correct="Boolean(currentQuestion.correct)"
            :correct-answer="currentQuestion.correctAnswer || ''"
            :explanation="currentQuestion.explanation || ''"
          />
          <p v-if="currentQuestion.answered && currentQuestion.example" class="example-line">
            <span>例句</span>{{ currentQuestion.example }}
          </p>

          <div class="question-actions">
            <template v-if="!currentQuestion.answered">
              <el-button
                type="primary"
                size="large"
                :loading="submitting"
                :disabled="currentQuestion.options.length === 0 && !draft.trim()"
                @click="submitAnswer()"
              >
                提交答案
              </el-button>
              <button
                type="button"
                class="ghost-link"
                :disabled="submitting"
                @click="submitAnswer('')"
              >
                不会，看答案
              </button>
            </template>
            <template v-else>
              <button
                ref="nextButton"
                type="button"
                class="next-button"
                :disabled="finishing"
                @click="next"
              >
                {{ allAnswered ? (finishing ? '正在结算…' : '查看结果') : '下一题' }}
                <el-icon><ArrowRight /></el-icon>
              </button>
              <span v-if="!allAnswered" class="enter-hint">按 Enter 继续</span>
            </template>
          </div>
        </div>
      </template>
    </template>
  </div>
</template>

<style scoped>
.word-form-practice-page {
  max-width: 820px;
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
  margin-bottom: 14px;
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

.practice-head p {
  margin-top: 7px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.6;
}

.progress-card {
  flex: 0 0 auto;
  padding: 13px 18px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--surface-2);
  text-align: center;
}

.progress-card span {
  display: block;
  color: var(--muted);
  font-size: 10px;
}

.progress-card strong {
  display: block;
  margin-top: 2px;
  color: var(--green);
  font-family: var(--font-mono);
  font-size: 22px;
  letter-spacing: 0.02em;
}

.progress-card strong small {
  color: var(--muted);
  font-size: 11px;
}

.progress-card > small {
  display: block;
  margin-top: 2px;
  color: var(--faint);
  font-size: 9px;
}

.focus-bar {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 11px 16px;
}

.answered-chip,
.correct-chip {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
  white-space: nowrap;
}

.correct-chip {
  color: var(--green);
}

.progress-track {
  flex: 1;
  height: 4px;
  overflow: hidden;
  border-radius: 999px;
  background: var(--surface-3);
}

.progress-track span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--green);
  transition: width 0.2s ease;
}

.question-card {
  margin-top: 12px;
  padding: 24px 26px;
}

.question-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.question-prompt {
  margin-top: 12px;
  font-family: var(--font-reading);
  font-size: clamp(22px, 3vw, 30px);
  font-weight: 500;
  letter-spacing: -0.02em;
  line-height: 1.35;
}

.question-hint {
  margin-top: 6px;
  color: var(--muted);
  font-size: 11px;
}

.answer-input {
  margin-top: 20px;
}

.answer-input :deep(.el-input__wrapper) {
  padding: 8px 14px;
}

.answer-input :deep(.el-input__inner) {
  font-family: var(--font-reading);
  font-size: 20px;
  letter-spacing: 0.01em;
}

.option-wrap {
  margin-top: 14px;
}

.option-wrap :deep(.q-prompt:empty) {
  display: none;
}

.option-wrap :deep(.q-meta) {
  margin-top: 0;
}

.your-answer {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-top: 18px;
  padding: 12px 14px;
  border: 1px solid var(--green-line);
  border-radius: 9px;
  background: var(--green-soft);
}

.your-answer.wrong {
  border-color: var(--rose-line);
  background: var(--rose-soft);
}

.your-answer span {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.06em;
}

.your-answer strong {
  color: var(--ink);
  font-family: var(--font-reading);
  font-size: 18px;
  font-weight: 500;
  overflow-wrap: anywhere;
}

.example-line {
  margin-top: 10px;
  padding: 10px 13px;
  border-left: 2px solid var(--line);
  color: var(--muted);
  font-size: 11px;
  line-height: 1.7;
}

.example-line span {
  margin-right: 8px;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
}

.question-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px dashed var(--line);
}

.ghost-link {
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--faint);
  font-size: 10px;
  text-decoration: underline;
  text-underline-offset: 3px;
  cursor: pointer;
}

.ghost-link:hover {
  color: var(--muted);
}

.ghost-link:disabled {
  cursor: wait;
  opacity: 0.5;
}

.next-button {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 10px 20px;
  border: 1px solid var(--green);
  border-radius: 10px;
  background: var(--green);
  color: var(--hero-ink);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  transition: 150ms ease;
}

.next-button:hover {
  filter: brightness(1.05);
}

.next-button:disabled {
  cursor: wait;
  opacity: 0.7;
}

.enter-hint {
  color: var(--faint);
  font-size: 9px;
}

.result-actions {
  display: flex;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 16px;
}

@media (max-width: 720px) {
  .practice-head {
    align-items: flex-start;
    flex-direction: column;
  }

  .question-card {
    padding: 20px 18px;
  }

  .question-actions {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
