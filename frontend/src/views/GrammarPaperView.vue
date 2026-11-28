<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowLeft, List, Right } from '@element-plus/icons-vue'
import GrammarAttemptDrawer from '@/components/grammar/GrammarAttemptDrawer.vue'
import GrammarExerciseList from '@/components/grammar/GrammarExerciseList.vue'
import { grammarApi } from '@/api'
import { completeTaskByRef } from '@/composables/useTaskCompletion'
import { errorMessage } from '@/utils/error'
import type {
  AttemptResult,
  GrammarExercise,
  PaperAttemptsResponse,
  PaperDetail,
  PaperSummary,
  PaperTopic,
} from '@/types/api'

const PASS_SCORE = 80
/** Target composition shown before generation; READY papers use their stored metrics. */
const TARGET_PROFILE: Record<number, [number, number, number]> = {
  1: [8, 4, 0],
  2: [3, 6, 3],
  3: [0, 4, 8],
}

const route = useRoute()
const router = useRouter()
const detail = ref<PaperDetail | null>(null)
const loading = ref(true)
const error = ref('')
const generating = ref(false)
const generationError = ref('')
const submitting = ref(false)
const result = ref<PaperAttemptsResponse | null>(null)
const answers = reactive<Record<string, string>>({})
const attemptDrawerOpen = ref(false)
// Question chosen in the attempt map: the main area switches to its single-question view.
const focusedExerciseId = ref('')

const paper = computed<PaperSummary | null>(() => detail.value?.paper ?? null)
const topic = computed<PaperTopic | null>(() => detail.value?.topic ?? null)
const exercises = computed<GrammarExercise[]>(() => detail.value?.exercises ?? [])
const ready = computed(() => paper.value?.status === 'READY')

const answered = computed(
  () => exercises.value.filter((exercise) => Boolean(answers[exercise.id]?.trim())).length,
)
const allAnswered = computed(
  () => exercises.value.length > 0 && answered.value === exercises.value.length,
)
const results = computed(() => toResultMap(result.value))
const masteredNode = computed(
  () => topic.value?.status === 'MASTERED' || result.value?.status === 'MASTERED',
)
const displayQuestionCount = computed(() => {
  const current = paper.value
  if (!current) return 0
  return current.status === 'READY' ? current.questionCount : current.targetQuestionCount
})

const drawerSections = computed(() => {
  const current = paper.value
  if (!current) return []
  return [
    {
      key: 'paper',
      label: current.title,
      exercises: exercises.value,
      answers,
      results: results.value,
    },
  ]
})
const hasAttemptLog = computed(() => exercises.value.length > 0)
// 侧边入口角标：优先提示错题数，判分前提示已作答数。
const attemptTabBadge = computed(() => {
  let wrong = 0
  let answeredCount = 0
  for (const exercise of exercises.value) {
    const item = results.value[exercise.id]
    if (item) {
      if (!item.correct) wrong += 1
    } else if (answers[exercise.id]?.trim()) {
      answeredCount += 1
    }
  }
  if (wrong > 0) return { count: wrong, wrong: true }
  return answeredCount > 0 ? { count: answeredCount, wrong: false } : null
})

const targetLine = computed(() => {
  const current = paper.value
  if (!current) return ''
  const [basic, medium, complex] = current.status === 'READY'
    ? [current.basicCount, current.mediumCount, current.complexCount]
    : TARGET_PROFILE[current.tier] ?? [0, 0, 0]
  const base = `基础 ${basic} · 中等 ${medium} · 复杂 ${complex}`
  return current.hardWordCount ? `${base}，难词 ${current.hardWordCount} 个` : base
})

const difficultyLine = computed(() => {
  const current = paper.value
  if (!current) return ''
  if (current.source === 'SEED') {
    return `内置体验卷（${current.questionCount} 题 · ${current.totalPoints} 分）`
  }
  const base = `基础 ${current.basicCount} · 中等 ${current.mediumCount} · 复杂 ${current.complexCount}`
  return current.hardWordCount ? `${base}，难词 ${current.hardWordCount} 个` : base
})

const resultHeading = computed(() => {
  const current = result.value
  if (!current) return ''
  if (current.passed) {
    if (current.allPapersPassed) return '三卷全部通过，节点已掌握。'
    if (current.status === 'MASTERED') return '本卷通过；节点此前已掌握。'
    return '本卷通过，下一档已解锁。'
  }
  if (current.status === 'MASTERED') return '本次未达标，但节点此前已掌握。'
  return '还没到 80 分，先把错题弄懂。'
})
const resultMessage = computed(() => {
  const current = result.value
  const paperInfo = paper.value
  if (!current || !paperInfo) return ''
  if (current.passed) {
    if (current.nextPaperTitle) return `下一张「${current.nextPaperTitle}」已经解锁；也可以先复盘错题。`
    if (current.nextSlug) return '下一关已经解锁，可以回到地图继续。'
    return '这个节点已经掌握，可以回到地图继续或复习。'
  }
  if (current.status === 'MASTERED') return '已掌握的节点不会因为一次低分回退。'
  return `本卷满分 ${paperInfo.totalPoints} 分，达到 ${PASS_SCORE} 分通过。`
})

function toResultMap(response: PaperAttemptsResponse | null): Record<string, AttemptResult> {
  const map: Record<string, AttemptResult> = {}
  response?.results.forEach((item) => {
    map[item.exerciseId] = item
  })
  return map
}

function clearAnswers(record: Record<string, string>) {
  Object.keys(record).forEach((key) => delete record[key])
}

function resetAttempts() {
  result.value = null
  attemptDrawerOpen.value = false
  focusedExerciseId.value = ''
  clearAnswers(answers)
}

function firstWrongExerciseId() {
  const wrong = exercises.value.find((exercise) => {
    const item = results.value[exercise.id]
    return item && !item.correct
  })
  return wrong?.id ?? ''
}

// 做题区域逐题展示：显式选中的题优先，判分前默认聚焦第一题。
function resolveFocus(
  list: GrammarExercise[],
  fallbackToFirst: boolean,
): { exercise: GrammarExercise; index: number } | null {
  if (!list.length) return null
  const explicit = list.findIndex((exercise) => exercise.id === focusedExerciseId.value)
  if (explicit >= 0) return { exercise: list[explicit], index: explicit }
  return fallbackToFirst ? { exercise: list[0], index: 0 } : null
}

const focusExercise = computed(() => resolveFocus(exercises.value, !result.value))
const activeExerciseId = computed(
  () => focusedExerciseId.value || focusExercise.value?.exercise.id || '',
)

function focusOn(exerciseId: string) {
  focusedExerciseId.value = exerciseId
  void nextTick(() => {
    setTimeout(() => {
      document
        .getElementById('question-focus-paper')
        ?.scrollIntoView({ behavior: 'smooth', block: 'start' })
    }, 40)
  })
}

function stepFocus(list: GrammarExercise[], index: number, delta: number) {
  const next = list[index + delta]
  if (next) focusOn(next.id)
}

function openAttemptDrawer(focusFirstWrong = false) {
  attemptDrawerOpen.value = true
  if (focusFirstWrong) {
    const id = firstWrongExerciseId()
    if (id) focusOn(id)
  }
}

async function load(slug: string, paperId: number) {
  loading.value = true
  error.value = ''
  generationError.value = ''
  resetAttempts()
  try {
    detail.value = await grammarApi.paper(paperId)
  } catch (err) {
    error.value = errorMessage(err, '加载试卷失败')
    detail.value = null
  } finally {
    loading.value = false
  }
  if (detail.value && detail.value.paper.status !== 'READY' && detail.value.aiConfigured) {
    void runGeneration(paperId)
  }
}

/**
 * A paper is generated in batches of at most six items. Keep asking until it is
 * READY (two calls for twelve items), then stop: the persisted paper is fixed.
 */
async function runGeneration(paperId: number) {
  if (generating.value) return
  generating.value = true
  generationError.value = ''
  try {
    for (let round = 0; round < 3; round++) {
      const progress = await grammarApi.generatePaper(paperId)
      detail.value = await grammarApi.paper(paperId)
      if (progress.status === 'READY' || progress.added === 0) break
    }
    if (detail.value && detail.value.paper.status !== 'READY') {
      generationError.value = 'AI 只生成了部分题目，可以重试补齐。'
    }
  } catch (err) {
    generationError.value = errorMessage(err, 'AI 组卷失败')
  } finally {
    generating.value = false
  }
}

function selectAnswer(exerciseId: string, option: string) {
  answers[exerciseId] = option
}

async function submit() {
  const current = detail.value
  if (!current || !paper.value) return
  if (!ready.value) {
    ElMessage.warning('试卷还在组卷中，请稍后')
    return
  }
  if (!allAnswered.value) {
    ElMessage.warning('先把题目全部作答')
    return
  }
  submitting.value = true
  try {
    const response = await grammarApi.submitPaper(
      paper.value.id,
      exercises.value.map((exercise) => ({
        exerciseId: exercise.id,
        answer: (answers[exercise.id] ?? '').trim(),
      })),
    )
    result.value = response
    // Land on the score panel even if the learner was reviewing a later question.
    focusedExerciseId.value = ''
    current.topic.mastery = response.mastery
    current.topic.status = response.status as PaperTopic['status']
    current.paper.bestScore = response.bestScore
    current.paper.passed = current.paper.passed || response.passed
    if (response.passed) {
      await completeTaskByRef('GRAMMAR', current.topic.id)
    }
    ElMessage({
      type: response.passed ? 'success' : 'warning',
      message: response.passed
        ? `本卷通过：${response.paperScore} 分`
        : `未通过：${response.paperScore} 分，需 ${PASS_SCORE} 分`,
    })
    setTimeout(() => {
      document.getElementById('paper-result')?.scrollIntoView({ behavior: 'smooth', block: 'center' })
    }, 60)
  } catch (err) {
    ElMessage.error(errorMessage(err, '提交失败'))
  } finally {
    submitting.value = false
  }
}

/** A paper is fixed; retaking it reuses the same questions and only clears local state. */
function retryPaper() {
  if (!paper.value) return
  resetAttempts()
  setTimeout(() => {
    document.getElementById('paper-section')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  }, 40)
}

function goPapers() {
  if (topic.value) {
    router.push(`/grammar/${topic.value.slug}/practice`)
  } else {
    router.push('/grammar')
  }
}

function goLesson() {
  if (topic.value) {
    router.push(`/grammar/${topic.value.slug}/lesson`)
  } else {
    router.push('/grammar')
  }
}

/** 编辑讲义在节点页，阅读页只读；讲义缺内容时回节点页补全。 */
function goNode() {
  if (topic.value) {
    router.push(`/grammar/${topic.value.slug}`)
  } else {
    router.push('/grammar')
  }
}

function goNextPaper() {
  const nextId = result.value?.nextPaperId
  if (nextId && topic.value) {
    router.push({
      name: 'grammar-paper',
      params: { slug: topic.value.slug, paperId: nextId },
    })
  }
}

function goNextTopic() {
  const slug = result.value?.nextSlug
  router.push(slug ? `/grammar/${slug}/practice` : '/grammar')
}

watch(
  () => [route.params.slug as string, route.params.paperId as string],
  ([slug, paperId]) => {
    if (slug && paperId) {
      load(slug, Number(paperId))
    }
  },
  { immediate: true },
)
</script>

<template>
  <div class="page paper-page">
    <div class="paper-topbar">
      <button type="button" class="back-link" @click="goPapers">
        <el-icon><ArrowLeft /></el-icon> 返回试卷列表
      </button>
      <button type="button" class="link-btn" @click="goLesson">回讲义</button>
    </div>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="10" />
    </div>
    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <div class="btn-row">
        <el-button @click="goPapers">回到试卷列表</el-button>
        <el-button @click="goLesson">回到讲义</el-button>
      </div>
    </div>

    <template v-else-if="detail && paper && topic">
      <header class="paper-head">
        <div>
          <div class="paper-tags">
            <span class="pill green">{{ topic.cefrLevel }}</span>
            <span class="pill">{{ masteredNode ? '复习模式' : '语法闯关' }}</span>
            <span class="pill amber">{{ paper.title }}</span>
            <span class="pill blue">{{ displayQuestionCount }} 题 · {{ paper.totalPoints }} 分</span>
          </div>
          <h1>{{ topic.title }} · {{ paper.title }}</h1>
          <p v-if="paper.source === 'SEED'">
            内置体验卷：AI 未配置时使用现有内置题组成；生成后同样固定保存。
          </p>
          <p v-else>
            {{ targetLine }}
            。试卷生成后固定，重做使用同一张卷。
          </p>
        </div>
        <div class="mastery-box">
          <span>当前掌握度</span>
          <strong>{{ Math.round(topic.mastery) }}<small>%</small></strong>
          <div class="mastery-rule">
            {{ masteredNode ? '重做不会回退掌握度' : '三卷逐档提升，每卷 80 分通过' }}
          </div>
        </div>
      </header>

      <section id="paper-section" class="exercise-section">
        <div v-if="paper.status === 'READY'" class="section-head">
          <div>
            <p class="eyebrow">CHALLENGE PAPER</p>
            <h2 class="section-title">{{ paper.title }}</h2>
            <p class="section-sub">
              {{ paper.questionCount }} 道题，按题型权重合计 {{ paper.totalPoints }} 分；
              {{ PASS_SCORE }} 分通过。实际难度：{{ difficultyLine }}。
            </p>
          </div>
          <span v-if="!result" class="answered">
            {{ answered }} / {{ exercises.length }} 已作答
          </span>
        </div>

        <div v-if="generating" class="card ai-state">
          <div>
            <strong>AI 正在组卷 {{ paper.questionCount }} / {{ paper.targetQuestionCount }}</strong>
            <p>
              每批最多 6 题，组满后试卷会固定保存；通常需要 20–60 秒。
              组卷完成后才能开始作答。
            </p>
          </div>
          <el-progress
            :percentage="paper.targetQuestionCount
              ? Math.round((paper.questionCount / paper.targetQuestionCount) * 100)
              : 0"
            :stroke-width="6"
            :show-text="false"
          />
        </div>

        <div v-if="generationError" class="card ai-error">
          <div>
            <strong>试卷暂未组完</strong>
            <p>
              {{ generationError }}
              讲义不完整时请先回节点页补全，再重试生成。
            </p>
          </div>
          <div class="ai-error-actions">
            <el-button v-if="generationError.includes('讲义')" size="small" @click="goNode">
              去补讲义
            </el-button>
            <el-button
              v-if="!generating"
              size="small"
              @click="paper && runGeneration(paper.id)"
            >
              重试组卷
            </el-button>
          </div>
        </div>

        <div v-if="!generating && !generationError && paper.status !== 'READY'" class="card empty-pool">
          <div>
            <strong>这张试卷还没有生成</strong>
            <p v-if="!detail.aiConfigured">
              当前 AI 未配置。基础卷会使用内置题组成体验卷；进阶卷和挑战卷需要配置 AI 后才能组卷。
            </p>
            <p v-else>
              组卷会按固定难度和题型配额生成 12 道题，生成后保存到数据库，不再改题。
            </p>
          </div>
          <el-button
            v-if="detail.aiConfigured && !generating"
            @click="runGeneration(paper.id)"
          >
            立即组卷
          </el-button>
          <el-button v-else @click="goPapers">回到试卷列表</el-button>
        </div>

        <template v-if="paper.status === 'READY' && exercises.length">
          <div v-if="focusExercise" id="question-focus-paper" class="focus-wrap">
            <GrammarExerciseList
              :exercises="[focusExercise.exercise]"
              :answers="answers"
              :results="results"
              :disabled="Boolean(result)"
              @select="selectAnswer"
            />
            <div class="focus-bar card">
              <div class="focus-bar-side">
                <el-button
                  v-if="result && focusedExerciseId"
                  plain
                  size="small"
                  @click="focusedExerciseId = ''"
                >
                  返回结算
                </el-button>
              </div>
              <div class="focus-bar-nav">
                <el-button
                  plain
                  size="small"
                  :disabled="focusExercise.index === 0"
                  @click="stepFocus(exercises, focusExercise.index, -1)"
                >
                  上一题
                </el-button>
                <span>
                  第 {{ focusExercise.index + 1 }} 题 · {{ focusExercise.exercise.points ?? 0 }} 分
                  · 共 {{ exercises.length }} 题
                </span>
                <el-button
                  plain
                  size="small"
                  :disabled="focusExercise.index >= exercises.length - 1"
                  @click="stepFocus(exercises, focusExercise.index, 1)"
                >
                  下一题
                </el-button>
              </div>
            </div>
          </div>

          <div v-if="!result" class="submit-bar">
            <div>
              <strong>{{ allAnswered ? '可以提交了' : '还有题目没有作答' }}</strong>
              <span>
                {{
                  allAnswered
                    ? '提交后按题型权重统一判分；主观题由 AI 批改，可能需要多等几秒。'
                    : '选择题凭判断选，改写 / 翻译 / 造句题把句子写进输入框。'
                }}
              </span>
            </div>
            <el-button
              type="primary"
              size="large"
              :loading="submitting"
              :disabled="!allAnswered"
              @click="submit"
            >
              提交本卷
            </el-button>
          </div>

          <div v-else-if="!focusExercise" id="paper-result" class="result-panel" :class="{ passed: result.passed }">
            <div class="result-score">
              <span>{{ result.passed ? 'PAPER PASSED' : 'PAPER CHECK' }}</span>
              <strong>{{ result.paperScore }}</strong>
              <small>掌握度 {{ result.mastery }}%</small>
            </div>
            <div class="result-copy">
              <h3>{{ resultHeading }}</h3>
              <p>
                你答对了 {{ result.correct }} / {{ result.total }} 题，本卷 {{ result.paperScore }} 分；
                本卷最好成绩 {{ result.bestScore }} 分。
                {{ resultMessage }}
              </p>
            </div>
            <div class="result-actions">
              <el-button plain @click="openAttemptDrawer(true)">
                {{ firstWrongExerciseId() ? '看错题解析' : '逐题解析' }}
              </el-button>
              <el-button @click="goPapers">回到试卷列表</el-button>
              <el-button plain @click="goLesson">回讲义</el-button>
              <el-button @click="retryPaper">再战本卷</el-button>
              <el-button v-if="result.nextPaperId" type="primary" @click="goNextPaper">
                {{ result.nextPaperTitle || '下一张试卷' }}
                <el-icon class="el-icon--right"><Right /></el-icon>
              </el-button>
              <el-button v-else-if="result.nextSlug" type="primary" @click="goNextTopic">
                下一关 <el-icon class="el-icon--right"><Right /></el-icon>
              </el-button>
            </div>
          </div>
        </template>
      </section>

      <!-- 页面入场动画的 transform 会把 fixed 的包含块从视口改成祖先，侧边入口必须 Teleport 到 body。 -->
      <Teleport to="body">
        <div v-if="hasAttemptLog && !attemptDrawerOpen" class="side-tabs">
          <button
            type="button"
            class="side-tab"
            title="查看做题情况"
            @click="openAttemptDrawer()"
          >
            <el-icon><List /></el-icon>
            <span>做题</span>
            <span v-if="attemptTabBadge" class="tab-count" :class="{ wrong: attemptTabBadge.wrong }">
              {{ attemptTabBadge.count }}
            </span>
          </button>
        </div>
      </Teleport>

      <GrammarAttemptDrawer
        v-model="attemptDrawerOpen"
        :sections="drawerSections"
        :active-exercise-id="activeExerciseId"
        @select="focusOn"
      />
    </template>
  </div>
</template>

<style scoped>
.paper-page {
  max-width: 920px;
  margin: 0 auto;
}

.paper-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 18px;
}

.back-link,
.link-btn {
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

.back-link:hover,
.link-btn:hover {
  color: var(--green);
}

/* 侧边入口：贴视口右缘，跟随做题情况抽屉的开合（与阅读详情页的目录按钮一致）。 */
.side-tabs {
  position: fixed;
  top: 50%;
  right: 0;
  z-index: 80;
  display: flex;
  flex-direction: column;
  gap: 10px;
  transform: translateY(-50%);
}

.side-tab {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 14px 10px;
  border: 1px solid var(--line);
  border-right: 0;
  border-radius: 10px 0 0 10px;
  background: var(--surface);
  box-shadow: var(--shadow-sm);
  color: var(--muted);
  font-size: 12px;
  cursor: pointer;
  transition: color 0.15s ease, border-color 0.15s ease;
}

.side-tab:hover,
.side-tab.active {
  border-color: var(--green-line);
  color: var(--green);
}

.tab-count {
  position: absolute;
  top: -7px;
  right: -7px;
  display: grid;
  place-items: center;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: 8px;
  background: var(--green);
  color: #fff;
  font-family: var(--font-mono);
  font-size: 9px;
  font-weight: 700;
}

.tab-count.wrong {
  background: var(--rose);
}

/* 单题聚焦视图：上一题/下一题在题目下方，方便连续作答。 */
.focus-wrap {
  display: grid;
  gap: 12px;
}

/*
 * 作答时题干是页面主体：讲义 / 错题列表沿用 14px 的紧凑排版，
 * 试卷页单独放大题干、选项和输入框，避免整张卡片糊成一片。
 */
.focus-wrap :deep(.question-shell) {
  gap: 14px;
}

.focus-wrap :deep(.q-number) {
  width: 32px;
  height: 32px;
  border-radius: 9px;
  background: var(--green-3);
  color: var(--green);
  font-size: 11px;
  font-weight: 600;
}

.focus-wrap :deep(.q-prompt) {
  padding-top: 0;
  font-size: 18px;
  font-weight: 600;
  line-height: 1.7;
  letter-spacing: -0.01em;
}

.focus-wrap :deep(.q-meta) {
  margin-top: 8px;
}

.focus-wrap :deep(.exercise-pill) {
  padding: 3px 7px;
  font-size: 9px;
}

.focus-wrap :deep(.option-list) {
  gap: 9px;
  margin-top: 18px;
}

.focus-wrap :deep(.option) {
  min-height: 46px;
  padding: 10px 14px;
}

.focus-wrap :deep(.option .el-radio__label) {
  font-size: 15px;
  line-height: 1.65;
  white-space: normal;
}

.focus-wrap :deep(.answer-input) {
  margin-top: 18px;
}

.focus-wrap :deep(.answer-input .el-textarea__inner) {
  font-size: 15px;
  line-height: 1.75;
}

.focus-bar {
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
  gap: 14px;
  padding: 12px 16px;
}

.focus-bar span {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 10px;
}

/* 左右等宽留白，题号导航始终居中；「返回结算」只在复盘时出现。 */
.focus-bar-side {
  display: flex;
  align-items: center;
}

.focus-bar-nav {
  display: flex;
  align-items: center;
  gap: 12px;
  justify-self: center;
  white-space: nowrap;
}

.paper-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 30px;
  margin-bottom: 26px;
}

.paper-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin-bottom: 12px;
}

.paper-head h1 {
  font-family: var(--font-reading);
  font-size: clamp(26px, 3.4vw, 38px);
  font-weight: 500;
  letter-spacing: -0.04em;
  line-height: 1.1;
}

.paper-head > div > p {
  max-width: 640px;
  margin-top: 10px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.7;
}

.mastery-box {
  flex: 0 0 190px;
  padding: 15px 17px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface);
  text-align: right;
}

.mastery-box > span {
  color: var(--muted);
  font-size: 10px;
}

.mastery-box strong {
  display: block;
  margin-top: 2px;
  font-family: var(--font-reading);
  font-size: 34px;
  font-weight: 600;
  letter-spacing: -0.03em;
  line-height: 1;
}

.mastery-box small {
  color: var(--muted);
  font-family: var(--font-ui);
  font-size: 12px;
}

.mastery-rule {
  margin-top: 7px;
  color: var(--faint);
  font-size: 8px;
  line-height: 1.5;
}

.exercise-section {
  margin-top: 10px;
}

.section-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 14px;
}

.section-title {
  margin-top: 4px;
  font-family: var(--font-reading);
  font-size: 26px;
  font-weight: 600;
  letter-spacing: -0.025em;
}

.section-sub {
  max-width: 680px;
  margin-top: 5px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.7;
}

.section-sub span {
  color: var(--faint);
}

.answered {
  flex: 0 0 auto;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 10px;
}

.ai-state {
  display: grid;
  gap: 16px;
  margin-bottom: 12px;
  padding: 20px;
  border-color: var(--green-line);
  background: var(--green-3);
}

.ai-state strong {
  font-size: 12px;
}

.ai-state p {
  margin-top: 4px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.65;
}

.ai-error {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
  padding: 14px 18px;
  border-color: var(--amber-line);
  background: var(--amber-soft);
}

.ai-error-actions {
  display: flex;
  flex: 0 0 auto;
  gap: 7px;
}

.ai-error strong {
  color: var(--amber-text);
  font-size: 12px;
}

.ai-error p {
  margin-top: 3px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.6;
}

.empty-pool {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  padding: 20px 22px;
}

.empty-pool strong {
  font-size: 12px;
}

.empty-pool p {
  max-width: 560px;
  margin-top: 4px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.65;
}

.submit-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  margin-top: 20px;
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

.result-panel {
  display: grid;
  grid-template-columns: 120px minmax(0, 1fr);
  gap: 22px;
  align-items: center;
  margin-top: 22px;
  padding: 22px 24px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: linear-gradient(135deg, var(--wash-a), var(--wash-b));
}

.result-panel.passed {
  border-color: var(--green-line);
}

.result-score {
  display: grid;
  justify-items: center;
  padding-right: 20px;
  border-right: 1px solid var(--line);
}

.result-score span {
  color: var(--muted);
  font-family: var(--font-mono);
  font-size: 8px;
  letter-spacing: 0.08em;
}

.result-score strong {
  font-family: var(--font-reading);
  font-size: 40px;
  font-weight: 600;
  line-height: 1.1;
}

.result-score small {
  color: var(--green);
  font-size: 9px;
}

.result-copy h3 {
  font-family: var(--font-reading);
  font-size: 21px;
  font-weight: 600;
}

.result-copy p {
  max-width: 560px;
  margin-top: 4px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.65;
}

.result-actions {
  display: flex;
  flex-wrap: wrap;
  grid-column: 1 / -1;
  justify-content: flex-start;
  gap: 7px;
  padding-top: 14px;
  border-top: 1px solid var(--line);
}

@media (max-width: 760px) {
  .paper-head {
    align-items: flex-start;
    flex-direction: column;
  }

  .focus-wrap :deep(.q-prompt) {
    font-size: 16px;
  }

  .focus-bar {
    grid-template-columns: 1fr;
    justify-items: center;
    gap: 10px;
  }

  .mastery-box {
    width: 100%;
    text-align: left;
  }

  .section-head {
    align-items: flex-start;
    flex-direction: column;
    gap: 6px;
  }

  .result-panel {
    grid-template-columns: 1fr;
  }

  .result-score {
    justify-items: start;
    padding: 0 0 12px;
    border-right: 0;
    border-bottom: 1px solid var(--line);
  }

  .result-actions {
    justify-content: flex-start;
  }

  .submit-bar,
  .ai-error,
  .empty-pool {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
