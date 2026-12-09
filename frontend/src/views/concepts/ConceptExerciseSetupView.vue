<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { ElMessage } from 'element-plus'
import { ArrowLeft, MagicStick } from '@element-plus/icons-vue'
import { conceptExerciseApi } from '@/api'
import { errorMessage } from '@/utils/error'
import type {
  ConceptExerciseDifficultyCode,
  ConceptExerciseLevel,
  ConceptExerciseSetup,
} from '@/types/api'

const route = useRoute()
const router = useRouter()

const nodeId = computed(() => Number(route.params.id))
const setup = ref<ConceptExerciseSetup | null>(null)
const loading = ref(true)
const error = ref('')
const selected = ref<ConceptExerciseDifficultyCode | null>(null)
const generating = ref(false)

const selectedLevel = computed(
  () => setup.value?.levels.find((level) => level.code === selected.value) ?? null,
)

const hasLegacyAttempts = computed(
  () => setup.value?.sets.some((set) => set.attemptCount > set.historyCount) ?? false,
)

const recommendedLabel = computed(() => {
  if (!setup.value) return ''
  return setup.value.levels.find((level) => level.code === setup.value?.recommendedDifficulty)?.label ?? ''
})

function levelPills(level: ConceptExerciseLevel): string[] {
  const pills = [`选择 ${level.mcqCount}`, `判断 ${level.trueFalseCount}`]
  if (level.produceCount > 0) pills.push(`造句 ${level.produceCount}`)
  if (level.transformCount > 0) pills.push(`改写 ${level.transformCount}`)
  pills.push(`完形 ${level.clozeCount} × ${level.clozeBlanks} 空`)
  pills.push(`阅读 ${level.readingCount} × ${level.readingQuestions} 题`)
  return pills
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
    selected.value = setup.value.recommendedDifficulty
  } catch (err) {
    error.value = errorMessage(err, '加载练习难度失败')
    setup.value = null
  } finally {
    loading.value = false
  }
}

async function generate() {
  if (!setup.value || !selected.value || generating.value) return
  if (!setup.value.aiConfigured) {
    ElMessage.warning('当前为演示模式或尚未配置 AI，无法生成练习')
    return
  }
  generating.value = true
  try {
    const detail = await conceptExerciseApi.generate(nodeId.value, selected.value)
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
          {{ setup.summary || '这个知识点还没有摘要。选一个难度，AI 会根据讲义内容出题。' }}
        </p>
        <div class="setup-meta">
          <span class="pill green">当前等级 {{ setup.cefrLevel }}</span>
          <span v-if="recommendedLabel" class="pill amber">推荐难度 · {{ recommendedLabel }}</span>
        </div>
      </header>

      <div v-if="!setup.aiConfigured" class="ai-notice">
        <strong>当前无法生成新练习</strong>
        <span>服务端使用演示模式或尚未配置 AI_API_KEY，配置后即可出题。已生成的练习仍可继续练习。</span>
      </div>

      <section class="level-section">
        <div class="section-head">
          <h2>选择难度</h2>
          <span>客观题自动判分，造句/改写由 AI 点评</span>
        </div>
        <div class="level-grid">
          <button
            v-for="level in setup.levels"
            :key="level.code"
            type="button"
            class="level-card"
            :class="{ selected: selected === level.code }"
            :disabled="generating"
            @click="selected = level.code"
          >
            <span class="level-top">
              <strong class="level-label">{{ level.label }}</strong>
              <span v-if="level.code === setup.recommendedDifficulty" class="pill green">推荐</span>
            </span>
            <span class="level-target">{{ level.target }} · {{ level.cefrHint }}</span>
            <span class="level-count">
              <strong>{{ level.totalQuestions }}</strong>
              <span>题</span>
              <em>· {{ level.maxScore }} 分</em>
            </span>
            <span class="level-pills">
              <span v-for="pill in levelPills(level)" :key="pill" class="level-pill">{{ pill }}</span>
            </span>
            <span class="level-time">约 {{ level.estimatedMinutes }} 分钟</span>
          </button>
        </div>
      </section>

      <div class="generate-bar card">
        <div class="generate-copy">
          <strong v-if="selectedLevel">
            {{ selectedLevel.label }} · {{ selectedLevel.totalQuestions }} 题 · {{ selectedLevel.maxScore }} 分
          </strong>
          <strong v-else>先选择一个难度</strong>
          <span>
            AI 会基于《{{ setup.conceptName }}》的讲义生成整套新题，通常需要 1–2 分钟。
          </span>
        </div>
        <el-button
          type="primary"
          size="large"
          :disabled="!selected || !setup.aiConfigured"
          :loading="generating"
          @click="generate"
        >
          <el-icon><MagicStick /></el-icon>
          {{ generating ? 'AI 正在出题…' : '开始生成' }}
        </el-button>
      </div>

      <div v-if="generating" class="card generating-card">
        <el-skeleton animated :rows="3" />
        <p>AI 正在分析讲义并编写题目，通常需要 1–2 分钟，最长等待 5 分钟。请勿关闭页面。</p>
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
          <span>{{ setup.sets.length }} 套</span>
        </div>

        <div v-if="setup.sets.length === 0" class="card empty-history">
          <strong>还没有生成过练习</strong>
          <p>选一个难度生成第一套；生成后会保存在这里，下次可以直接重练。</p>
        </div>

        <div v-else class="history-list">
          <p v-if="hasLegacyAttempts" class="legacy-note">
            更早的交卷只保留累计次数与最佳分；逐题回顾从本版本开始保存。
          </p>
          <div v-for="set in setup.sets" :key="set.id" class="history-row card">
            <div class="history-main">
              <span class="pill">{{ set.difficultyLabel }}</span>
              <strong>{{ set.totalQuestions }} 题 · {{ set.maxScore }} 分</strong>
              <span class="history-date">生成于 {{ fmtDate(set.createdAt) }}</span>
            </div>
            <div class="history-score">
              <span>最佳 <strong>{{ bestScoreLabel(set.bestScore, set.maxScore) }}</strong></span>
              <span>已练 {{ set.attemptCount }} 次</span>
            </div>
            <el-button v-if="set.historyCount > 0" text @click="openHistory(set.id)">
              做题记录 {{ set.historyCount }}
            </el-button>
            <el-button @click="openSet(set.id)">继续练习</el-button>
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

.level-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(190px, 1fr));
  gap: 12px;
}

.level-card {
  display: flex;
  flex-direction: column;
  gap: 7px;
  padding: 16px 16px 14px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--ink);
  text-align: left;
  cursor: pointer;
  transition: border-color 0.15s ease, box-shadow 0.15s ease, transform 0.15s ease;
}

.level-card:hover:not(:disabled) {
  border-color: var(--green-2);
  box-shadow: var(--shadow-sm);
  transform: translateY(-1px);
}

.level-card.selected {
  border-color: var(--green);
  box-shadow: 0 0 0 2px var(--green-soft);
}

.level-card:disabled {
  cursor: wait;
  opacity: 0.7;
}

.level-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.level-label {
  font-family: var(--font-reading);
  font-size: 20px;
  font-weight: 600;
  letter-spacing: -0.02em;
}

.level-target {
  color: var(--muted);
  font-size: 11px;
}

.level-count {
  display: flex;
  align-items: baseline;
  gap: 5px;
  margin-top: 2px;
  font-family: var(--font-mono);
  font-size: 11px;
  color: var(--faint);
}

.level-count strong {
  color: var(--green);
  font-family: var(--font-reading);
  font-size: 30px;
  font-weight: 600;
  letter-spacing: -0.03em;
  line-height: 1;
}

.level-count em {
  font-style: normal;
}

.level-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-top: 2px;
}

.level-pill {
  padding: 1px 7px;
  border-radius: 7px;
  background: var(--surface-2);
  color: var(--muted);
  font-size: 9px;
}

.level-time {
  margin-top: auto;
  padding-top: 4px;
  color: var(--faint);
  font-size: 10px;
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

.legacy-note {
  color: var(--faint);
  font-size: 10px;
  line-height: 1.6;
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
