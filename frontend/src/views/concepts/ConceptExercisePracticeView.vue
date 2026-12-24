<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Grid } from '@element-plus/icons-vue'
import QuestionChoice from '@/components/question/QuestionChoice.vue'
import QuestionComposite from '@/components/question/QuestionComposite.vue'
import QuestionFillBlank from '@/components/question/QuestionFillBlank.vue'
import QuestionOpen from '@/components/question/QuestionOpen.vue'
import ConceptExerciseResult from '@/components/concept/ConceptExerciseResult.vue'
import ContentDrawer from '@/components/common/ContentDrawer.vue'
import WordCollectToolbar from '@/components/common/WordCollectToolbar.vue'
import { conceptExerciseApi } from '@/api'
import { errorMessage } from '@/utils/error'
import { examTypeLabel, isChoiceType, isCompositeType } from '@/utils/exam'
import type {
  ConceptExerciseDraftSnapshot,
  ConceptExerciseQuestion,
  ConceptExerciseSaveDraftRequest,
  ConceptExerciseSetDetail,
  ConceptExerciseSubmitResponse,
} from '@/types/api'

const route = useRoute()
const router = useRouter()

const setId = computed(() => Number(route.params.setId))
const paper = ref<ConceptExerciseSetDetail | null>(null)
const loading = ref(true)
const error = ref('')
const submitting = ref(false)
const result = ref<ConceptExerciseSubmitResponse | null>(null)
const focusIndex = ref(0)
const mapOpen = ref(false)
const answers = reactive<Record<number, string>>({})
/** 题干/选项/材料里的选词收生词：只收词，不查词、不展示释义。 */
const pageRoot = ref<HTMLElement | null>(null)
const vocabSource = computed(() =>
  paper.value ? `${paper.value.conceptName} · ${paper.value.difficultyLabel}`.slice(0, 120) : '概念练习',
)

const answeredCount = computed(() => {
  if (!paper.value) return 0
  return paper.value.questions.filter((question) => (answers[question.index] ?? '').trim()).length
})

const progressPercent = computed(() => {
  if (!paper.value || paper.value.totalQuestions === 0) return 0
  return Math.round((answeredCount.value / paper.value.totalQuestions) * 100)
})

const currentQuestion = computed<ConceptExerciseQuestion | null>(
  () => paper.value?.questions[focusIndex.value] ?? null,
)

/* ---- 未交卷作答快照：本地节流自动保存，离开/隐藏页面时兜底落盘 ---- */
type SaveState = 'idle' | 'saving' | 'saved' | 'error'
const saveState = ref<SaveState>('idle')
const savedAt = ref<string | null>(null)
const saveLabel = computed(() => {
  if (saveState.value === 'saving') return '正在保存作答…'
  if (saveState.value === 'error') return '作答保存失败，请检查网络'
  if (saveState.value === 'saved') {
    return savedAt.value ? `已保存 ${dayjs(savedAt.value).format('HH:mm')}` : '作答已保存'
  }
  return '未交卷作答会自动保存'
})
let saveTimer: ReturnType<typeof setTimeout> | null = null
let saveChain: Promise<void> = Promise.resolve()
let saveDirty = false
let restoring = false
let draftExists = false
let leavingHandled = false
let disposed = false

function clearSaveTimer() {
  if (saveTimer) {
    clearTimeout(saveTimer)
    saveTimer = null
  }
}

function activeSetId(): number | null {
  if (!paper.value || result.value) return null
  return paper.value.id
}

function captureDraft(): ConceptExerciseSaveDraftRequest | null {
  if (!paper.value) return null
  return {
    answers: paper.value.questions
      .map((question) => ({
        index: question.index,
        answer: (answers[question.index] ?? '').trim(),
      }))
      .filter((item) => item.answer.length > 0),
    lastQuestionIndex: focusIndex.value,
  }
}

function scheduleSave() {
  if (restoring || disposed || activeSetId() == null || submitting.value) return
  const hasAnswers = answeredCount.value > 0
  if (!hasAnswers && !draftExists) return
  saveDirty = true
  saveState.value = 'saving'
  clearSaveTimer()
  saveTimer = setTimeout(() => {
    saveTimer = null
    void queueDraftSave()
  }, 600)
}

function queueDraftSave(): Promise<void> {
  const currentSetId = activeSetId()
  if (currentSetId == null || !saveDirty) return saveChain
  const payload = captureDraft()
  if (!payload) return saveChain
  saveDirty = false
  saveChain = saveChain
    .catch(() => undefined)
    .then(async () => {
      if (result.value || submitting.value || paper.value?.id !== currentSetId) {
        // 交卷或切换套卷时丢弃这次保存；如果只是交卷中，保留脏标记供失败后重试。
        if (!result.value && paper.value?.id === currentSetId) saveDirty = true
        return
      }
      try {
        const response = await conceptExerciseApi.saveDraft(currentSetId, payload)
        if (!saveDirty) {
          saveState.value = response.answeredCount > 0 ? 'saved' : 'idle'
          savedAt.value = response.savedAt ?? null
          draftExists = response.answeredCount > 0
        }
      } catch {
        if (!result.value && paper.value?.id === currentSetId) {
          saveDirty = true
          saveState.value = 'error'
        }
      }
    })
  return saveChain
}

async function flushDraftSave(): Promise<boolean> {
  clearSaveTimer()
  if (activeSetId() == null) return true
  if (saveDirty) {
    await queueDraftSave()
  } else {
    await saveChain.catch(() => undefined)
  }
  return saveState.value !== 'error'
}

function sendDraftOnHide() {
  if (restoring || disposed || submitting.value) return
  const currentSetId = activeSetId()
  if (currentSetId == null) return
  const payload = captureDraft()
  if (!payload) return
  if (payload.answers.length === 0 && !draftExists) return
  if (!saveDirty && saveState.value === 'saved' && payload.answers.length > 0) return
  conceptExerciseApi.saveDraftKeepalive(currentSetId, payload)
}

function onPageHide() {
  sendDraftOnHide()
}

function onVisibilityChange() {
  if (document.visibilityState === 'hidden') sendDraftOnHide()
}

function applyDraft(draft: ConceptExerciseDraftSnapshot | null | undefined) {
  if (!paper.value || !draft || draft.answers.length === 0) return
  let applied = 0
  for (const item of draft.answers) {
    if (item.index in answers && item.answer) {
      answers[item.index] = item.answer
      applied += 1
    }
  }
  if (applied === 0) return
  const maxIndex = Math.max(0, paper.value.questions.length - 1)
  focusIndex.value = Math.min(Math.max(draft.lastQuestionIndex ?? 0, 0), maxIndex)
  draftExists = true
  saveState.value = 'saved'
  savedAt.value = draft.updatedAt
  ElMessage.info('已恢复上次未交卷的作答')
}

async function load() {
  if (!Number.isFinite(setId.value)) {
    error.value = '练习不存在'
    loading.value = false
    return
  }
  restoring = true
  loading.value = true
  error.value = ''
  result.value = null
  mapOpen.value = false
  focusIndex.value = 0
  clearSaveTimer()
  saveState.value = 'idle'
  savedAt.value = null
  saveDirty = false
  draftExists = false
  try {
    paper.value = await conceptExerciseApi.detail(setId.value)
    resetAnswers()
    applyDraft(paper.value.draft)
  } catch (err) {
    error.value = errorMessage(err, '加载练习失败')
    paper.value = null
  } finally {
    loading.value = false
    await nextTick()
    restoring = false
  }
}

function resetAnswers() {
  Object.keys(answers).forEach((key) => delete answers[Number(key)])
  paper.value?.questions.forEach((question) => {
    answers[question.index] = ''
  })
}

function step(delta: number) {
  if (!paper.value) return
  const next = focusIndex.value + delta
  if (next >= 0 && next < paper.value.questions.length) {
    focusIndex.value = next
  }
}

function jumpTo(index: number) {
  focusIndex.value = index
}

async function submit() {
  if (!paper.value || submitting.value) return
  const unanswered = paper.value.totalQuestions - answeredCount.value
  if (unanswered > 0) {
    try {
      await ElMessageBox.confirm(
        `还有 ${unanswered} 题未作答，未作答按错误计分，确认交卷？`,
        '交卷',
        {
          confirmButtonText: '交卷',
          cancelButtonText: '继续作答',
          type: 'warning',
        },
      )
    } catch {
      return
    }
  }
  submitting.value = true
  clearSaveTimer()
  try {
    // 等正在进行的草稿保存结束，避免它晚于交卷写入而留下过期草稿。
    await saveChain.catch(() => undefined)
    const body = paper.value.questions.map((question) => ({
      index: question.index,
      answer: (answers[question.index] ?? '').trim(),
    }))
    result.value = await conceptExerciseApi.submit(paper.value.id, body)
    saveDirty = false
    draftExists = false
    saveState.value = 'idle'
    savedAt.value = null
    mapOpen.value = false
  } catch (err) {
    ElMessage.error(errorMessage(err, '提交失败，请重试'))
  } finally {
    submitting.value = false
    if (!result.value && saveDirty) scheduleSave()
  }
}

async function retry() {
  await load()
}

function backToSetup() {
  if (paper.value) {
    router.push({ name: 'concept-practice', params: { id: paper.value.conceptNodeId } })
  }
}

function backToStudy() {
  if (paper.value) {
    router.push({ name: 'concept-study', params: { id: paper.value.conceptNodeId } })
  }
}

function openHistory() {
  router.push({ name: 'concept-exercise-history', params: { setId: setId.value } })
}

function answerPlaceholder(type: string): string {
  if (type === 'PRODUCE') return '用英语写出一个完整句子…'
  if (type === 'TRANSFORM') return '写出改写后的句子…'
  return '用英语写出你的答案…'
}

watch(answers, scheduleSave, { deep: true })
watch(focusIndex, scheduleSave)

onMounted(() => {
  void load()
  window.addEventListener('pagehide', onPageHide)
  document.addEventListener('visibilitychange', onVisibilityChange)
})

onBeforeRouteLeave(async () => {
  if (leavingHandled) return
  leavingHandled = true
  if (activeSetId() == null || result.value || submitting.value) return
  const saved = await flushDraftSave()
  if (!saved) {
    ElMessage.warning('作答保存失败，请检查网络后重试')
  } else if (answeredCount.value > 0) {
    ElMessage.success('作答已保存，下次可继续')
  }
})

onBeforeUnmount(() => {
  if (!result.value) sendDraftOnHide()
  disposed = true
  clearSaveTimer()
  window.removeEventListener('pagehide', onPageHide)
  document.removeEventListener('visibilitychange', onVisibilityChange)
})
</script>

<template>
  <div ref="pageRoot" class="page concept-practice-page">
    <div class="practice-topbar">
      <button type="button" class="back-link" @click="backToSetup">← 返回难度选择</button>
      <button type="button" class="back-link" @click="openHistory">做题记录</button>
    </div>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="9" />
    </div>

    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <div class="error-actions">
        <el-button @click="load">重试</el-button>
        <el-button text @click="router.push({ name: 'concepts' })">返回概念知识</el-button>
      </div>
    </div>

    <template v-else-if="paper">
      <header class="practice-head card">
        <div class="head-copy">
          <div class="practice-tags">
            <span class="pill green">{{ paper.mode === 'MEMORY' ? '要点记忆' : paper.difficultyLabel }}</span>
            <span class="pill amber">{{ paper.totalQuestions }} 题 · {{ paper.maxScore }} 分</span>
          </div>
          <h1>{{ paper.conceptName }}</h1>
          <p v-if="paper.mode === 'MEMORY'">选择题、填空题按标准答案判分；造句题由 AI 点评。</p>
          <p v-else>客观题按标准答案判分，完形/阅读按小题计分；造句/改写由 AI 点评。</p>
        </div>
        <div v-if="!result" class="progress-card">
          <span>已答</span>
          <strong>{{ answeredCount }}<small> / {{ paper.totalQuestions }}</small></strong>
        </div>
      </header>

      <ConceptExerciseResult v-if="result" :result="result">
        <div class="result-actions">
          <el-button @click="openHistory">做题记录</el-button>
          <el-button @click="retry">再练一次</el-button>
          <el-button @click="backToSetup">再做一套</el-button>
          <el-button type="primary" @click="backToStudy">返回讲义</el-button>
        </div>
      </ConceptExerciseResult>

      <template v-else>
        <div class="focus-bar card">
          <div class="answered-chip">{{ answeredCount }} / {{ paper.totalQuestions }} 已作答</div>
          <span class="save-state" :class="saveState">{{ saveLabel }}</span>
        </div>

        <div v-if="currentQuestion" class="focus-question card answer-reader">
          <QuestionComposite
            v-if="isCompositeType(currentQuestion.type)"
            :index="focusIndex + 1"
            :prompt="currentQuestion.prompt"
            :material="currentQuestion.material || ''"
            :sub-questions="currentQuestion.subQuestions"
            v-model="answers[currentQuestion.index]"
          >
            <template #meta>
              <span class="pill">{{ examTypeLabel(currentQuestion.type) }}</span>
              <span class="pill amber">{{ currentQuestion.subQuestions.length }} 个小题</span>
            </template>
          </QuestionComposite>

          <QuestionChoice
            v-else-if="isChoiceType(currentQuestion.type)"
            :index="focusIndex + 1"
            :prompt="currentQuestion.prompt"
            :options="currentQuestion.options"
            v-model="answers[currentQuestion.index]"
          >
            <template #meta>
              <span class="pill">{{ examTypeLabel(currentQuestion.type) }}</span>
            </template>
          </QuestionChoice>

          <QuestionFillBlank
            v-else-if="currentQuestion.type === 'FILL_BLANK'"
            :index="focusIndex + 1"
            :prompt="currentQuestion.prompt"
            v-model="answers[currentQuestion.index]"
            :maxlength="300"
          >
            <template #meta>
              <span class="pill">{{ examTypeLabel(currentQuestion.type) }}</span>
            </template>
          </QuestionFillBlank>

          <QuestionOpen
            v-else
            :index="focusIndex + 1"
            :prompt="currentQuestion.prompt"
            v-model="answers[currentQuestion.index]"
            :placeholder="answerPlaceholder(currentQuestion.type)"
            :maxlength="500"
          >
            <template #meta>
              <span class="pill">{{ examTypeLabel(currentQuestion.type) }}</span>
            </template>
          </QuestionOpen>
        </div>

        <div class="focus-nav">
          <el-button plain size="small" :disabled="focusIndex === 0" @click="step(-1)">
            上一题
          </el-button>
          <span>第 {{ focusIndex + 1 }} 题 · 共 {{ paper.totalQuestions }} 题</span>
          <el-button
            plain
            size="small"
            :disabled="focusIndex >= paper.questions.length - 1"
            @click="step(1)"
          >
            下一题
          </el-button>
        </div>

        <div class="submit-bar card">
          <div class="submit-copy">
            <strong>{{ answeredCount === paper.totalQuestions ? '可以交卷了' : '还有题目未作答' }}</strong>
            <span>未作答按错误计分；未交卷作答会自动保存，下次可继续；交卷后可以再练一次同一套题。</span>
            <div class="progress-track">
              <span :style="{ width: `${progressPercent}%` }" />
            </div>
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
              <em>{{ answeredCount }}/{{ paper.totalQuestions }}</em>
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
              <span>已作答</span>
              <strong>{{ answeredCount }}<small> / {{ paper.totalQuestions }}</small></strong>
            </div>
            <div class="progress-track">
              <span :style="{ width: `${progressPercent}%` }" />
            </div>
          </div>

          <div class="map-grid">
            <button
              v-for="(question, i) in paper.questions"
              :key="question.index"
              type="button"
              class="map-dot"
              :class="{ answered: (answers[question.index] ?? '').trim(), active: i === focusIndex }"
              :title="`第 ${i + 1} 题 · ${examTypeLabel(question.type)}`"
              @click="jumpTo(i)"
            >
              {{ i + 1 }}
            </button>
          </div>

          <div class="map-legend">
            <span><i />未作答</span>
            <span><i class="answered" />已作答</span>
            <span><i class="active" />当前题</span>
          </div>
        </ContentDrawer>
      </template>
    </template>

    <WordCollectToolbar :root="pageRoot" origin="concept-practice" :source-doc="vocabSource" />
  </div>
</template>

<style scoped>
.concept-practice-page {
  max-width: 920px;
  margin: 0 auto;
}

.practice-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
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

.practice-head p {
  margin-top: 7px;
  color: var(--muted);
  font-size: 13px;
  line-height: 1.7;
}

.progress-card {
  flex: 0 0 auto;
  padding: 14px 20px;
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
  font-size: 24px;
  letter-spacing: 0.02em;
}

.progress-card small {
  color: var(--muted);
  font-size: 12px;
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
  font-size: 11px;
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

.focus-nav {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  margin-top: 12px;
}

.focus-question {
  margin-top: 12px;
  padding: 24px 28px;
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
}

.submit-copy {
  min-width: 0;
  flex: 1;
}

.submit-copy strong {
  display: block;
  font-size: 13px;
}

.submit-copy span {
  display: block;
  margin-top: 2px;
  color: var(--faint);
  font-size: 11px;
  line-height: 1.6;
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

.result-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 16px;
}

@media (max-width: 720px) {
  .practice-head {
    align-items: flex-start;
    flex-direction: column;
  }

  .focus-question {
    padding: 18px 16px;
  }

  .focus-question :deep(.question-shell) {
    gap: 8px;
  }

  .focus-question :deep(.material-block) {
    padding: 14px 15px;
  }

  .submit-bar {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
