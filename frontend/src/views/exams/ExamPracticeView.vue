<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Grid } from '@element-plus/icons-vue'
import QuestionChoice from '@/components/question/QuestionChoice.vue'
import QuestionComposite from '@/components/question/QuestionComposite.vue'
import QuestionOpen from '@/components/question/QuestionOpen.vue'
import ExamResultPanel from '@/components/exam/ExamResultPanel.vue'
import ContentDrawer from '@/components/common/ContentDrawer.vue'
import WordCollectToolbar from '@/components/common/WordCollectToolbar.vue'
import { examsApi } from '@/api'
import { errorMessage } from '@/utils/error'
import { examTypeLabel, fmtClock, isChoiceType, isCompositeType } from '@/utils/exam'
import type {
  ExamMode,
  ExamProgressRequest,
  ExamStartQuestion,
  ExamStartResponse,
  ExamSubmitResponse,
} from '@/types/api'

const route = useRoute()
const router = useRouter()

const paperId = computed(() => Number(route.params.id))
const mode = computed<ExamMode>(() =>
  String(route.query.mode ?? '').toLowerCase() === 'practice' ? 'PRACTICE' : 'EXAM',
)
const isPractice = computed(() => mode.value === 'PRACTICE')

const started = ref<ExamStartResponse | null>(null)
const loading = ref(true)
const errorText = ref('')
const submitting = ref(false)
const autoSubmitted = ref(false)
const result = ref<ExamSubmitResponse | null>(null)
const focusIndex = ref(0)
const mapOpen = ref(false)
const answers = reactive<Record<number, string>>({})
/** 练习模式「不会做」标记：交卷时按错题计，并随进度一起保存。 */
const skipped = reactive<Record<number, boolean>>({})
function isSkipped(questionId: number): boolean {
  return Boolean(skipped[questionId])
}
/** 题干/材料/选项里的选词收生词：只收词，不查词、不展示释义。 */
const pageRoot = ref<HTMLElement | null>(null)
const vocabSource = computed(() => (started.value?.paperName ?? '').slice(0, 120))

/* ---- 倒计时：仅考试模式；以服务端 deadline 为准，归零自动交卷 ---- */
const remainingSeconds = ref(0)
let ticker: ReturnType<typeof setInterval> | null = null

const countdownClass = computed(() => {
  if (remainingSeconds.value <= 60) return 'urgent'
  if (remainingSeconds.value <= 5 * 60) return 'warn'
  return ''
})
const answeredCount = computed(() =>
  started.value
    ? started.value.questions.filter((q) => !isSkipped(q.id) && (answers[q.id] ?? '').trim()).length
    : 0,
)
const skippedCount = computed(() =>
  started.value ? started.value.questions.filter((q) => isSkipped(q.id)).length : 0,
)
const resolvedCount = computed(() => answeredCount.value + skippedCount.value)
const allResolved = computed(
  () => Boolean(started.value) && resolvedCount.value === started.value?.questions.length,
)
const unresolvedCount = computed(() =>
  started.value ? started.value.questions.length - resolvedCount.value : 0,
)
const progressPercent = computed(() => {
  if (!started.value || started.value.questions.length === 0) return 0
  return Math.round((resolvedCount.value / started.value.questions.length) * 100)
})

function stopTicker() {
  if (ticker) {
    clearInterval(ticker)
    ticker = null
  }
}

function startTicker() {
  stopTicker()
  if (!started.value || isPractice.value || !started.value.deadline) return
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

/* ---- 练习模式：本地节流自动保存，返回/离开页面时强制落盘 ---- */
type SaveState = 'idle' | 'saving' | 'saved' | 'error'
const saveState = ref<SaveState>('idle')
const saveLabel = computed(() => {
  if (!isPractice.value) return ''
  if (saveState.value === 'saving') return '正在保存进度…'
  if (saveState.value === 'error') return '进度保存失败，请检查网络'
  if (saveState.value === 'saved') return '进度已保存，下次可继续练习'
  return '自动保存进度'
})
let saveTimer: ReturnType<typeof setTimeout> | null = null
let saveChain: Promise<void> = Promise.resolve()
let saveDirty = false
let restoring = false
let leavingHandled = false
let disposed = false

function clearSaveTimer() {
  if (saveTimer) {
    clearTimeout(saveTimer)
    saveTimer = null
  }
}

function activePracticeAttemptId(): number | null {
  if (!started.value || result.value || !isPractice.value) return null
  return started.value.attemptId
}

function captureProgress(): ExamProgressRequest | null {
  if (!started.value) return null
  return {
    answers: started.value.questions.map((question) => {
      const skip = isSkipped(question.id)
      return {
        questionId: question.id,
        answer: skip ? '' : answers[question.id] ?? '',
        skipped: skip,
      }
    }),
    lastQuestionIndex: focusIndex.value,
  }
}

function scheduleSave() {
  if (restoring || activePracticeAttemptId() == null) return
  saveDirty = true
  saveState.value = 'saving'
  clearSaveTimer()
  saveTimer = setTimeout(() => {
    saveTimer = null
    void queueProgressSave()
  }, 600)
}

function queueProgressSave(): Promise<void> {
  const attemptId = activePracticeAttemptId()
  if (attemptId == null || !saveDirty) return saveChain
  const payload = captureProgress()
  if (!payload) return saveChain
  saveDirty = false
  saveChain = saveChain
    .catch(() => undefined)
    .then(async () => {
      if (result.value || started.value?.attemptId !== attemptId) return
      try {
        await examsApi.saveProgress(attemptId, payload)
        if (!saveDirty) saveState.value = 'saved'
      } catch {
        if (!result.value && started.value?.attemptId === attemptId) {
          saveDirty = true
          saveState.value = 'error'
        }
      }
    })
  return saveChain
}

async function flushProgressSave(): Promise<boolean> {
  clearSaveTimer()
  if (activePracticeAttemptId() == null) return true
  saveDirty = true
  await queueProgressSave()
  return saveState.value !== 'error'
}

async function begin() {
  restoring = true
  loading.value = true
  errorText.value = ''
  result.value = null
  autoSubmitted.value = false
  focusIndex.value = 0
  mapOpen.value = false
  stopTicker()
  clearSaveTimer()
  saveState.value = 'idle'
  saveDirty = false
  leavingHandled = false
  Object.keys(answers).forEach((key) => delete answers[Number(key)])
  Object.keys(skipped).forEach((key) => delete skipped[Number(key)])
  try {
    const response = await examsApi.start(paperId.value, mode.value)
    if (disposed || leavingHandled) {
      if (mode.value === 'EXAM') {
        void examsApi.abandonAttempt(response.attemptId).catch(() => undefined)
      }
      return
    }
    started.value = response
    response.questions.forEach((question) => {
      answers[question.id] = ''
    })
    for (const saved of response.savedAnswers ?? []) {
      if (!(saved.questionId in answers)) continue
      if (isPractice.value && saved.skipped) {
        skipped[saved.questionId] = true
        answers[saved.questionId] = ''
      } else {
        answers[saved.questionId] = saved.answer ?? ''
      }
    }
    const maxIndex = Math.max(0, response.questions.length - 1)
    focusIndex.value = Math.min(Math.max(response.lastQuestionIndex ?? 0, 0), maxIndex)
    if (response.resumed) {
      saveState.value = 'saved'
      ElMessage.info('已恢复上次练习进度')
    }
    if (mode.value === 'EXAM') startTicker()
  } catch (err) {
    errorText.value = errorMessage(err, '开始作答失败')
    started.value = null
  } finally {
    loading.value = false
    await nextTick()
    restoring = false
  }
}

async function submit() {
  if (!started.value || submitting.value) return
  if (!allResolved.value && !autoSubmitted.value) {
    ElMessage.warning(
      isPractice.value
        ? `还有 ${unresolvedCount.value} 题未作答，可作答或标记不会做后再交卷`
        : `还有 ${unresolvedCount.value} 题未作答`,
    )
    return
  }
  submitting.value = true
  stopTicker()
  try {
    const body = started.value.questions.map((question) => {
      const skip = isPractice.value && isSkipped(question.id)
      return {
        questionId: question.id,
        answer: skip ? '' : (answers[question.id] ?? '').trim(),
        skipped: skip,
      }
    })
    result.value = await examsApi.submit(started.value.attemptId, body)
    clearSaveTimer()
    saveDirty = false
    mapOpen.value = false
  } catch (err) {
    ElMessage.error(errorMessage(err, '提交失败'))
    if (mode.value === 'EXAM') startTicker() // 时间还没走完的话允许继续作答
  } finally {
    submitting.value = false
  }
}

async function leaveSitting() {
  stopTicker()
  clearSaveTimer()
  if (!started.value || result.value) return
  if (isPractice.value) {
    const saved = await flushProgressSave()
    if (saved) {
      ElMessage.success('练习进度已保存，下次可继续')
    } else {
      ElMessage.warning('练习进度保存失败，请检查网络后重试')
    }
    return
  }
  const attemptId = started.value.attemptId
  try {
    await examsApi.abandonAttempt(attemptId)
  } catch {
    // 清理失败不影响返回；下次开考会清理同一试卷遗留的进行中考试。
  }
}

const currentQuestion = computed<ExamStartQuestion | null>(
  () => started.value?.questions[focusIndex.value] ?? null,
)
const currentSkipped = computed(() => {
  const question = currentQuestion.value
  return isPractice.value && question != null && isSkipped(question.id)
})

function toggleSkip() {
  if (!isPractice.value || !currentQuestion.value) return
  const id = currentQuestion.value.id
  if (isSkipped(id)) {
    delete skipped[id]
  } else {
    skipped[id] = true
    answers[id] = ''
  }
}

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

watch(
  [paperId, mode],
  ([id]) => {
    if (leavingHandled) return
    if (Number.isFinite(id) && id > 0) void begin()
  },
  { immediate: true },
)

watch(answers, scheduleSave, { deep: true })
watch(skipped, scheduleSave, { deep: true })
watch(focusIndex, scheduleSave)

onBeforeRouteLeave(async () => {
  if (leavingHandled) return
  leavingHandled = true
  await leaveSitting()
})

onBeforeUnmount(() => {
  disposed = true
  stopTicker()
  clearSaveTimer()
})
</script>

<template>
  <div ref="pageRoot" class="page practice-page">
    <div class="practice-topbar">
      <button
        type="button"
        class="back-link"
        :disabled="submitting"
        @click="router.push(`/exams/${paperId}`)"
      >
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
            <span class="pill" :class="isPractice ? '' : 'amber'">
              {{ isPractice ? '练习模式' : '考试模式' }}
            </span>
            <span class="pill amber">{{ started.questions.length }} 题 · {{ started.totalScore }} 分</span>
          </div>
          <h1>{{ started.paperName }}</h1>
          <p v-if="autoSubmitted" class="overtime-note">超时自动交卷，本题卷按已提交内容判分。</p>
        </div>
        <div v-if="isPractice" class="countdown practice-clock">
          <span>练习模式</span>
          <strong>{{ result ? '已完成' : '不限时' }}</strong>
        </div>
        <div v-else class="countdown" :class="result ? '' : countdownClass">
          <span>{{ result ? '本次用时' : '剩余时间' }}</span>
          <strong>{{ result?.elapsedSeconds != null ? fmtClock(result.elapsedSeconds) : fmtClock(remainingSeconds) }}</strong>
        </div>
      </header>

      <ExamResultPanel v-if="result" :result="result">
        <div class="result-actions">
          <el-button @click="router.push(`/exams/${paperId}`)">返回试卷</el-button>
          <el-button @click="router.push(`/exams`)">试卷列表</el-button>
          <el-button type="primary" @click="begin">
            {{ isPractice ? '再练一次' : '再考一次' }}
          </el-button>
        </div>
      </ExamResultPanel>

      <template v-else>
        <div class="focus-bar card">
          <div class="answered-chip">
            {{ answeredCount }} / {{ started.questions.length }} 已作答
            <template v-if="isPractice && skippedCount > 0"> · 不会做 {{ skippedCount }} 题</template>
          </div>
          <div v-if="isPractice" class="save-state" :class="saveState">{{ saveLabel }}</div>
        </div>

        <div
          v-if="currentQuestion"
          class="focus-question card answer-reader"
          :class="{ skipped: currentSkipped }"
        >
          <QuestionComposite
            v-if="isCompositeType(currentQuestion.type)"
            :index="focusIndex + 1"
            :type="currentQuestion.type"
            :prompt="currentQuestion.prompt"
            :material="currentQuestion.material || ''"
            :word-bank="currentQuestion.wordBank || []"
            :sub-questions="currentQuestion.subQuestions || []"
            v-model="answers[currentQuestion.id]"
            :disabled="currentSkipped"
          >
            <template #meta>
              <span class="pill">{{ examTypeLabel(currentQuestion.type) }}</span>
              <span class="pill green">{{ currentQuestion.score }} 分</span>
              <span class="pill amber">{{ currentQuestion.subQuestions?.length || 0 }} 个小题</span>
              <span v-if="currentSkipped" class="pill amber">不会做</span>
            </template>
          </QuestionComposite>
          <QuestionChoice
            v-else-if="isChoiceType(currentQuestion.type)"
            :index="focusIndex + 1"
            :prompt="currentQuestion.prompt"
            :options="currentQuestion.options"
            v-model="answers[currentQuestion.id]"
            :disabled="currentSkipped"
          >
            <template #meta>
              <span class="pill">{{ examTypeLabel(currentQuestion.type) }}</span>
              <span class="pill green">{{ currentQuestion.score }} 分</span>
              <span v-if="currentSkipped" class="pill amber">不会做</span>
            </template>
          </QuestionChoice>
          <QuestionOpen
            v-else
            :index="focusIndex + 1"
            :prompt="currentQuestion.prompt"
            v-model="answers[currentQuestion.id]"
            :placeholder="answerPlaceholder(currentQuestion.type)"
            :maxlength="answerMaxlength(currentQuestion.type)"
            :disabled="currentSkipped"
          >
            <template #meta>
              <span class="pill">{{ examTypeLabel(currentQuestion.type) }}</span>
              <span class="pill green">{{ currentQuestion.score }} 分</span>
              <span v-if="currentSkipped" class="pill amber">不会做</span>
            </template>
          </QuestionOpen>

          <div v-if="isPractice" class="skip-row">
            <el-button v-if="currentSkipped" plain type="warning" size="small" @click="toggleSkip">
              取消标记不会做
            </el-button>
            <el-button v-else plain size="small" @click="toggleSkip">标记不会做</el-button>
            <span class="skip-hint">
              {{
                currentSkipped
                  ? '已标记不会做，交卷时本题按错题计'
                  : '不会做的题可标记跳过，交卷时按错题计'
              }}
            </span>
          </div>
        </div>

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

        <div class="submit-bar">
          <div>
            <strong>{{ allResolved ? '可以交卷了' : `还有 ${unresolvedCount} 题未作答` }}</strong>
            <span v-if="isPractice">
              不会做的题可标记「不会做」跳过，交卷时按错题计；不限时作答，中途返回会自动保存进度，下次可继续；写作题由 AI 评分，可能要多等几秒。
            </span>
            <span v-else>倒计时归零会自动交卷；写作题由 AI 评分，可能要多等几秒。</span>
          </div>
          <el-button type="primary" size="large" :loading="submitting" @click="submit">
            交卷
          </el-button>
        </div>

        <Teleport to="body">
          <div v-if="!mapOpen" class="side-tabs">
            <button type="button" class="side-tab" title="打开答题卡" @click="mapOpen = true">
              <el-icon><Grid /></el-icon>
              <span>答题卡</span>
              <em>{{ resolvedCount }}/{{ started.questions.length }}</em>
            </button>
          </div>
        </Teleport>

        <ContentDrawer
          v-model="mapOpen"
          title="答题卡"
          eyebrow="QUESTION MAP"
          direction="rtl"
          size="min(320px, 86vw)"
        >
          <div class="map-summary">
            <div class="map-summary-head">
              <span>
                已作答 {{ answeredCount }}
                <template v-if="isPractice"> · 不会做 {{ skippedCount }}</template>
              </span>
              <strong>{{ resolvedCount }}<small> / {{ started.questions.length }}</small></strong>
            </div>
            <div class="progress-track">
              <span :style="{ width: `${progressPercent}%` }" />
            </div>
          </div>

          <div class="map-grid">
            <button
              v-for="(question, i) in started.questions"
              :key="question.id"
              type="button"
              class="map-dot"
              :class="{
                answered: !isSkipped(question.id) && (answers[question.id] ?? '').trim(),
                skipped: isPractice && isSkipped(question.id),
                active: i === focusIndex,
              }"
              :title="`第 ${i + 1} 题 · ${examTypeLabel(question.type)}${isSkipped(question.id) ? ' · 不会做' : ''}`"
              @click="focusIndex = i"
            >
              {{ i + 1 }}
            </button>
          </div>

          <div class="map-legend">
            <span><i />未作答</span>
            <span><i class="answered" />已作答</span>
            <span v-if="isPractice"><i class="skipped" />不会做</span>
            <span><i class="active" />当前题</span>
          </div>
        </ContentDrawer>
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

.back-link:hover:not(:disabled) {
  color: var(--green);
}

.back-link:disabled {
  cursor: not-allowed;
  opacity: 0.5;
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

.save-state {
  color: var(--faint);
  font-size: 10px;
}

.save-state.saved {
  color: var(--green);
}

.save-state.error {
  color: var(--rose);
}

.practice-clock strong {
  font-family: var(--font-reading);
  letter-spacing: 0;
}

.focus-nav {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  margin-top: 12px;
}

.focus-question {
  margin-top: 12px;
  padding: 22px 24px;
}

.focus-question.skipped {
  border-color: var(--amber-line);
}

.skip-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px dashed var(--line);
}

.skip-hint {
  color: var(--faint);
  font-size: 11px;
}

.side-tabs {
  position: fixed;
  top: 50%;
  right: 0;
  z-index: 80;
  transform: translateY(-50%);
}

.side-tab {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 5px;
  padding: 13px 9px;
  border: 1px solid var(--line);
  border-right: 0;
  border-radius: 10px 0 0 10px;
  background: var(--surface);
  box-shadow: var(--shadow-sm);
  color: var(--muted);
  font-size: 11px;
  cursor: pointer;
  transition: color 0.15s ease, border-color 0.15s ease;
}

.side-tab:hover {
  border-color: var(--green-2);
  color: var(--green);
}

.side-tab em {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
  font-style: normal;
}

.map-summary {
  padding: 2px 0 16px;
  border-bottom: 1px solid var(--line);
}

.map-summary-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
}

.map-summary-head > span {
  color: var(--muted);
  font-size: 11px;
}

.map-summary-head strong {
  color: var(--green);
  font-family: var(--font-mono);
  font-size: 22px;
  letter-spacing: 0.01em;
}

.map-summary-head small {
  color: var(--muted);
  font-size: 11px;
}

.map-summary .progress-track {
  width: 100%;
  margin-top: 10px;
}

.progress-track {
  width: min(280px, 100%);
  height: 4px;
  margin-top: 9px;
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

.map-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 8px;
  margin-top: 18px;
}

.map-dot {
  display: grid;
  place-items: center;
  width: 100%;
  aspect-ratio: 1;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: var(--surface-2);
  color: var(--muted);
  font-family: var(--font-mono);
  font-size: 11px;
  cursor: pointer;
  transition: 150ms ease;
}

.map-dot:hover {
  border-color: var(--green-2);
}

.map-dot.answered {
  border-color: var(--green-line);
  background: var(--green-soft);
  color: var(--green);
}

.map-dot.skipped {
  border-color: var(--amber-line);
  background: var(--amber-soft);
  color: var(--amber-text);
}

.map-dot.active {
  outline: 2px solid var(--green);
  outline-offset: 1px;
}

.map-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  margin-top: 18px;
  color: var(--faint);
  font-size: 10px;
}

.map-legend span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.map-legend i {
  width: 10px;
  height: 10px;
  border: 1px solid var(--line);
  border-radius: 3px;
  background: var(--surface-2);
}

.map-legend i.answered {
  border-color: var(--green-line);
  background: var(--green-soft);
}

.map-legend i.skipped {
  border-color: var(--amber-line);
  background: var(--amber-soft);
}

.map-legend i.active {
  border-color: var(--green);
  outline: 1px solid var(--green);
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
