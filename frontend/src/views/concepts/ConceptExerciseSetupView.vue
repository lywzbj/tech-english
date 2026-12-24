<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { ElMessage } from 'element-plus'
import { ArrowLeft, MagicStick } from '@element-plus/icons-vue'
import { conceptExerciseApi } from '@/api'
import { errorMessage } from '@/utils/error'
import type {
  ConceptExerciseSetup,
  ConceptMemoryPracticeConfig,
} from '@/types/api'

const route = useRoute()
const router = useRouter()

const FALLBACK_MEMORY: ConceptMemoryPracticeConfig = {
  minQuestions: 10,
  maxQuestions: 30,
  defaultQuestions: 10,
  mixes: [],
}

const nodeId = computed(() => Number(route.params.id))
const setup = ref<ConceptExerciseSetup | null>(null)
const loading = ref(true)
const error = ref('')
const generating = ref(false)
const questionCount = ref(FALLBACK_MEMORY.defaultQuestions)

const memoryConfig = computed(() => setup.value?.memoryPractice ?? FALLBACK_MEMORY)
const memorySets = computed(
  () => setup.value?.sets.filter((set) => set.mode === 'MEMORY') ?? [],
)
const currentMix = computed(
  () =>
    memoryConfig.value.mixes.find((mix) => mix.questionCount === questionCount.value) ?? null,
)

const sliderMarks = computed<Record<number, string>>(() => {
  const { minQuestions, maxQuestions } = memoryConfig.value
  const marks: Record<number, string> = {
    [minQuestions]: String(minQuestions),
    [maxQuestions]: String(maxQuestions),
  }
  for (const step of [15, 20, 25]) {
    if (step > minQuestions && step < maxQuestions) {
      marks[step] = String(step)
    }
  }
  return marks
})

const recommendedLabel = computed(() => {
  if (!setup.value) return ''
  return setup.value.levels.find((level) => level.code === setup.value?.recommendedDifficulty)?.label ?? ''
})

function formatQuestionTooltip(value: number): string {
  return `${value} 题`
}

function fmtDate(value: string | null | undefined): string {
  return value ? dayjs(value).format('YYYY-MM-DD HH:mm') : '—'
}

function bestScoreLabel(bestScore: number | null | undefined, maxScore: number): string {
  return bestScore == null ? '—' : `${bestScore} / ${maxScore}`
}

async function load() {
  if (!Number.isFinite(nodeId.value)) {
    error.value = '知识点不存在'
    loading.value = false
    return
  }
  loading.value = true
  error.value = ''
  try {
    setup.value = await conceptExerciseApi.setup(nodeId.value)
    questionCount.value = setup.value.memoryPractice?.defaultQuestions ?? FALLBACK_MEMORY.defaultQuestions
  } catch (err) {
    error.value = errorMessage(err, '加载练习设置失败')
    setup.value = null
  } finally {
    loading.value = false
  }
}

async function generate() {
  if (!setup.value || generating.value) return
  if (!setup.value.aiConfigured) {
    ElMessage.warning('当前为演示模式或尚未配置 AI，无法生成练习')
    return
  }
  generating.value = true
  try {
    const detail = await conceptExerciseApi.generateMemory(nodeId.value, questionCount.value)
    ElMessage.success('练习已生成')
    router.push({ name: 'concept-exercise', params: { setId: detail.id } })
  } catch (err) {
    ElMessage.error(errorMessage(err, 'AI 出题失败，请重试'))
  } finally {
    generating.value = false
  }
}

function openSet(setId: number) {
  router.push({ name: 'concept-exercise', params: { setId } })
}

function openHistory(setId: number) {
  router.push({ name: 'concept-exercise-history', params: { setId } })
}

function backToStudy() {
  router.push({ name: 'concept-study', params: { id: nodeId.value } })
}

onMounted(load)
</script>

<template>
  <div class="page practice-setup-page">
    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="8" />
    </div>

    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <div class="error-actions">
        <el-button @click="load">重试</el-button>
        <el-button text @click="router.push({ name: 'concepts' })">返回概念知识</el-button>
      </div>
    </div>

    <template v-else-if="setup">
      <header class="setup-head">
        <button type="button" class="back-link" @click="backToStudy">
          <el-icon><ArrowLeft /></el-icon>
          返回讲义
        </button>
        <p class="eyebrow">PRACTICE</p>
        <h1 class="setup-title">{{ setup.conceptName }}</h1>
        <p class="setup-summary">
          {{ setup.summary || '这个知识点还没有摘要。AI 会根据讲义要点生成记忆练习。' }}
        </p>
        <div class="setup-meta">
          <span class="pill green">当前等级 {{ setup.cefrLevel }}</span>
          <span v-if="recommendedLabel" class="pill amber">难度按当前等级匹配 · {{ recommendedLabel }}</span>
        </div>
      </header>

      <div v-if="!setup.aiConfigured" class="ai-notice">
        <strong>当前无法生成新练习</strong>
        <span>服务端使用演示模式或尚未配置 AI_API_KEY，配置后即可出题。已生成的练习仍可继续练习。</span>
      </div>

      <section class="count-section">
        <div class="section-head">
          <h2>要点记忆练习</h2>
          <span>选择题为主，搭配填空题和造句题</span>
        </div>
        <div class="count-card card">
          <div class="count-top">
            <div class="count-display">
              <strong>{{ questionCount }}</strong>
              <span>题</span>
            </div>
            <div class="mix-pills">
              <span class="mix-pill">
                选择 <strong>{{ currentMix?.mcqCount ?? 0 }}</strong>
              </span>
              <span class="mix-pill">
                填空 <strong>{{ currentMix?.fillBlankCount ?? 0 }}</strong>
              </span>
              <span class="mix-pill">
                造句 <strong>{{ currentMix?.produceCount ?? 0 }}</strong>
              </span>
            </div>
          </div>

          <el-slider
            v-model="questionCount"
            class="count-slider"
            :min="memoryConfig.minQuestions"
            :max="memoryConfig.maxQuestions"
            :step="1"
            :marks="sliderMarks"
            :disabled="generating"
            :format-tooltip="formatQuestionTooltip"
          />

          <p class="count-note">
            拖动滑块选择题量：最少 {{ memoryConfig.minQuestions }} 道，一次最多
            {{ memoryConfig.maxQuestions }} 道。题目会围绕讲义里的关键要点，帮助你读完后记住核心规则和易错点。
          </p>
        </div>
      </section>

      <div class="generate-bar card">
        <div class="generate-copy">
          <strong>要点记忆 · {{ questionCount }} 题 · {{ questionCount }} 分</strong>
          <span>
            AI 会基于《{{ setup.conceptName }}》的讲义生成新题，通常需要 1–2 分钟。
          </span>
        </div>
        <el-button
          type="primary"
          size="large"
          :disabled="!setup.aiConfigured || generating"
          :loading="generating"
          @click="generate"
        >
          <el-icon><MagicStick /></el-icon>
          {{ generating ? 'AI 正在出题…' : '开始生成' }}
        </el-button>
      </div>

      <div v-if="generating" class="card generating-card">
        <el-skeleton animated :rows="3" />
        <p>AI 正在围绕讲义要点出题，通常需要 1–2 分钟，最长等待 5 分钟。请勿关闭页面。</p>
      </div>

      <section v-if="setup.subPoints?.length" class="subpoint-section">
        <div class="section-head">
          <h2>细分知识点</h2>
          <span>错得多的会在下次出题时提高比重</span>
        </div>
        <div class="subpoint-grid">
          <span
            v-for="point in setup.subPoints"
            :key="point.label"
            class="subpoint-chip"
            :class="{ weak: point.weak, untrained: point.attempts === 0 }"
          >
            <strong>{{ point.label }}</strong>
            <em v-if="point.accuracy !== null && point.accuracy !== undefined">
              {{ point.accuracy }}%
            </em>
            <em v-else>未练</em>
            <small v-if="point.attempts">{{ point.correct }} / {{ point.attempts }}</small>
          </span>
        </div>
        <p class="subpoint-note">
          细分点来自讲义小节标题，练习中不显示；交卷后的做题记录里会标出每题所属的细分点。
        </p>
      </section>

      <section class="history-section">
        <div class="section-head">
          <h2>已生成的练习</h2>
          <span>{{ memorySets.length }} 套</span>
        </div>

        <div v-if="memorySets.length === 0" class="card empty-history">
          <strong>还没有生成过要点练习</strong>
          <p>选好题量生成第一套；生成后会保存在这里，下次可以直接重练。</p>
        </div>

        <div v-else class="history-list">
          <div v-for="set in memorySets" :key="set.id" class="history-row card">
            <div class="history-main">
              <span class="pill">要点记忆</span>
              <strong>{{ set.totalQuestions }} 题 · {{ set.maxScore }} 分</strong>
              <span class="history-date">生成于 {{ fmtDate(set.createdAt) }}</span>
              <span v-if="set.draftAnsweredCount" class="pill amber">
                未交卷 · 已答 {{ set.draftAnsweredCount }} 题
              </span>
            </div>
            <div class="history-score">
              <span>最佳 <strong>{{ bestScoreLabel(set.bestScore, set.maxScore) }}</strong></span>
              <span>已练 {{ set.attemptCount }} 次</span>
            </div>
            <el-button v-if="set.historyCount > 0" text @click="openHistory(set.id)">
              做题记录 {{ set.historyCount }}
            </el-button>
            <el-button @click="openSet(set.id)">
              {{ set.draftAnsweredCount ? '继续作答' : '继续练习' }}
            </el-button>
          </div>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped>
.practice-setup-page {
  max-width: 1040px;
  margin: 0 auto;
}

.setup-head {
  margin-bottom: 26px;
}

.back-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-bottom: 16px;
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

.setup-head .eyebrow {
  margin-bottom: 10px;
}

.setup-title {
  overflow-wrap: anywhere;
  font-family: var(--font-reading);
  font-size: clamp(30px, 4vw, 46px);
  font-weight: 600;
  letter-spacing: -0.04em;
  line-height: 1.1;
}

.setup-summary {
  max-width: 760px;
  margin-top: 12px;
  color: var(--muted);
  font-size: 13px;
  line-height: 1.8;
  white-space: pre-wrap;
}

.setup-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin-top: 14px;
}

.ai-notice {
  display: grid;
  gap: 4px;
  margin-bottom: 18px;
  padding: 13px 16px;
  border: 1px solid var(--amber-line);
  border-radius: var(--radius-sm);
  background: var(--amber-soft);
  color: var(--amber-text);
  font-size: 12px;
  line-height: 1.7;
}

.ai-notice strong {
  font-size: 12px;
}

.section-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 14px;
  margin-bottom: 12px;
}

.section-head h2 {
  font-family: var(--font-reading);
  font-size: 19px;
  font-weight: 600;
}

.section-head > span {
  color: var(--faint);
  font-size: 10px;
}

.count-card {
  padding: 20px 24px 12px;
}

.count-top {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 18px;
  flex-wrap: wrap;
}

.count-display {
  display: flex;
  align-items: baseline;
  gap: 5px;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 11px;
}

.count-display strong {
  color: var(--green);
  font-family: var(--font-reading);
  font-size: 44px;
  font-weight: 600;
  letter-spacing: -0.04em;
  line-height: 1;
}

.mix-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.mix-pill {
  padding: 4px 10px;
  border-radius: 9px;
  background: var(--surface-2);
  color: var(--muted);
  font-size: 10px;
}

.mix-pill strong {
  color: var(--green);
  font-family: var(--font-mono);
  font-size: 11px;
}

.count-slider {
  margin: 22px 6px 6px;
}

.count-note {
  margin-top: 14px;
  color: var(--faint);
  font-size: 10px;
  line-height: 1.7;
}

.generate-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  margin-top: 18px;
  padding: 18px 22px;
}

.generate-copy strong {
  display: block;
  font-size: 13px;
}

.generate-copy span {
  display: block;
  margin-top: 3px;
  color: var(--faint);
  font-size: 10px;
  line-height: 1.6;
}

.generating-card {
  margin-top: 14px;
  padding: 18px 20px;
}

.generating-card p {
  margin-top: 10px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.7;
}

.subpoint-section {
  margin-top: 26px;
}

.subpoint-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
}

.subpoint-chip {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  padding: 6px 10px;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: var(--surface);
}

.subpoint-chip strong {
  font-size: 11px;
  font-weight: 500;
}

.subpoint-chip em {
  color: var(--green);
  font-family: var(--font-mono);
  font-size: 10px;
  font-style: normal;
}

.subpoint-chip small {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
}

.subpoint-chip.weak {
  border-color: var(--amber-line);
  background: var(--amber-soft);
}

.subpoint-chip.weak em {
  color: var(--amber-text);
}

.subpoint-chip.untrained em {
  color: var(--faint);
}

.subpoint-note {
  margin-top: 8px;
  color: var(--faint);
  font-size: 10px;
  line-height: 1.7;
}

.history-section {
  margin-top: 30px;
}

.empty-history {
  padding: 24px 22px;
}

.empty-history strong {
  font-size: 13px;
}

.empty-history p {
  margin-top: 5px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.7;
}

.history-list {
  display: grid;
  gap: 9px;
}

.history-row {
  display: flex;
  align-items: center;
  gap: 18px;
  padding: 14px 18px;
}

.history-main {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 9px;
  min-width: 0;
}

.history-main strong {
  font-size: 12px;
}

.history-date {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
}

.history-score {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-left: auto;
  color: var(--muted);
  font-size: 10px;
  white-space: nowrap;
}

.history-score strong {
  color: var(--green);
}

.error-actions {
  display: flex;
  gap: 8px;
}

@media (max-width: 720px) {
  .generate-bar {
    align-items: flex-start;
    flex-direction: column;
  }

  .history-row {
    align-items: flex-start;
    flex-direction: column;
    gap: 10px;
  }

  .history-score {
    margin-left: 0;
  }
}
</style>
