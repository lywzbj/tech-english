<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { Reading } from '@element-plus/icons-vue'
import { use } from 'echarts/core'
import { RadarChart } from 'echarts/charts'
import { CanvasRenderer } from 'echarts/renderers'
import type { EChartsOption } from 'echarts'
import VChart from 'vue-echarts'
import { dashboardApi } from '@/api'
import { errorMessage } from '@/utils/error'
import { useTheme } from '@/composables/useTheme'
import type {
  ConceptReviewItem,
  ConceptReviewReason,
  Dashboard,
  VocabCard,
} from '@/types/api'

use([RadarChart, CanvasRenderer])

const router = useRouter()
const dashboard = ref<Dashboard | null>(null)
const loading = ref(true)
const error = ref('')

const skills = computed(() => dashboard.value?.skills ?? [])
const stats = computed(() => dashboard.value?.stats)
const dailyReview = computed(() => dashboard.value?.dailyReview)
const concepts = computed(() => dailyReview.value?.concepts ?? [])
const vocab = computed(() => dailyReview.value?.vocab)
const nextConcept = computed(() => concepts.value[0] ?? null)
const vocabPending = computed(
  () => (vocab.value?.dueCount ?? 0) + (vocab.value?.upcomingCount ?? 0),
)
const totalPending = computed(
  () => (dailyReview.value?.conceptTotal ?? 0) + vocabPending.value,
)
const hasReview = computed(() => {
  const review = dailyReview.value
  if (!review) return false
  return (
    review.conceptTotal > 0 ||
    review.vocab.dueCount > 0 ||
    review.vocab.upcomingCount > 0 ||
    review.vocab.cards.length > 0
  )
})
const focusReasonText = computed(() => {
  const item = nextConcept.value
  if (!item) return ''
  return item.reasons.map((reason) => reasonLabel(reason, item)).join(' · ')
})
const dayLabel = computed(() => {
  const date = dailyReview.value?.date
  return (date ? dayjs(date) : dayjs()).format('MMM D').toUpperCase()
})
const examLabel = computed(() => {
  if (!dashboard.value?.examDate) return '还没有设置考试日期'
  return `${dayjs(dashboard.value.examDate).format('YYYY年M月D日')} · 还有 ${dashboard.value.daysToExam} 天`
})

function reasonLabel(reason: ConceptReviewReason, item?: ConceptReviewItem) {
  if (reason === 'YESTERDAY') return '昨天学过'
  if (reason === 'EBBINGHAUS') return '即将遗忘'
  return item && item.wrongCount > 0 ? `习题曾错 ${item.wrongCount} 题` : '习题曾错'
}

function reasonClass(reason: ConceptReviewReason) {
  if (reason === 'YESTERDAY') return 'green'
  if (reason === 'EBBINGHAUS') return 'amber'
  return 'blue'
}

function fmtDate(value?: string | null) {
  return value ? dayjs(value).format('MM/DD') : ''
}

function vocabDueLabel(card: VocabCard) {
  return dayjs(card.nextReviewAt).valueOf() <= Date.now() ? '已到期' : '即将遗忘'
}

function openConcept(item: ConceptReviewItem) {
  router.push({ name: 'concept-study', params: { id: item.nodeId } })
}

function openConceptPractice(item: ConceptReviewItem) {
  router.push({ name: 'concept-practice', params: { id: item.nodeId } })
}

function openReview() {
  router.push('/review')
}

const { current: themeId } = useTheme()

/** echarts paints to canvas, so colors are read from the active skin's CSS tokens. */
function cssToken(name: string, fallback: string) {
  const value = getComputedStyle(document.documentElement).getPropertyValue(name).trim()
  return value || fallback
}

// themeId is part of the result so switching skins recomputes the chart option.
const radarColors = computed(() => ({
  theme: themeId.value,
  muted: cssToken('--muted', '#67746a'),
  line: cssToken('--line', '#e3e7e3'),
  green: cssToken('--green', '#245c43'),
}))

const skillOption = computed<EChartsOption>(() => {
  const ink = radarColors.value
  return {
    radar: {
      indicator: skills.value.map((skill) => ({ name: skill.label, max: 100 })),
      radius: '63%',
      splitNumber: 4,
      axisName: { color: ink.muted, fontSize: 11 },
      splitLine: { lineStyle: { color: ink.line } },
      splitArea: { show: false },
      axisLine: { lineStyle: { color: ink.line } },
    },
    series: [
      {
        type: 'radar',
        symbol: 'circle',
        symbolSize: 5,
        lineStyle: { color: ink.green, width: 2 },
        itemStyle: { color: ink.green },
        areaStyle: { color: ink.green, opacity: 0.16 },
        data: [{ value: skills.value.map((skill) => skill.value), name: '能力' }],
      },
    ],
  }
})

async function load() {
  loading.value = true
  error.value = ''
  try {
    dashboard.value = await dashboardApi.get()
  } catch (err) {
    error.value = errorMessage(err, '加载看板失败')
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page dashboard">
    <div v-if="loading" class="loading-grid">
      <el-skeleton animated :rows="8" />
    </div>

    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <el-button @click="load">重试</el-button>
    </div>

    <template v-else-if="dashboard && dailyReview">
      <header class="hero">
        <div>
          <p class="eyebrow">TODAY · {{ dayLabel }}</p>
          <h1 class="hero-title">{{ dashboard.greeting }}</h1>
          <p class="hero-sub">
            今天先回顾快忘掉的内容。目标 IELTS {{ dashboard.targetBand?.toFixed(1) ?? '—' }}，
            {{ examLabel }}。
          </p>
        </div>
        <div class="hero-side">
          <div class="day-progress">
            <div class="day-progress-head">
              <span>今日回顾</span>
              <strong>{{ totalPending }} 项</strong>
            </div>
            <div class="review-summary-grid">
              <div>
                <span>待回顾概念</span>
                <strong>{{ dailyReview.conceptTotal }}</strong>
              </div>
              <div>
                <span>待复习单词</span>
                <strong>{{ vocabPending }}</strong>
              </div>
            </div>
            <span class="day-progress-note">
              今日已回顾 {{ dailyReview.conceptsReviewedToday }} 个概念；打开讲义会自动推进下次回顾时间。
            </span>
          </div>
        </div>
      </header>

      <section class="stats-grid">
        <article class="stat-card">
          <span class="stat-label">连续学习</span>
          <strong>{{ stats?.streakDays }}<small>天</small></strong>
          <p>每天 10 分钟也算连续</p>
          <span class="stat-icon">◷</span>
        </article>
        <article class="stat-card">
          <span class="stat-label">本周投入</span>
          <strong>{{ stats?.weekMinutes }}<small>分钟</small></strong>
          <p>按已完成任务估算</p>
          <span class="stat-icon">↗</span>
        </article>
        <article class="stat-card">
          <span class="stat-label">待复习词汇</span>
          <strong>{{ stats?.dueVocab }}<small>个</small></strong>
          <p>24 小时内另有 {{ vocab?.upcomingCount ?? 0 }} 个即将遗忘</p>
          <span class="stat-icon">Aa</span>
        </article>
        <article class="stat-card">
          <span class="stat-label">待回顾概念</span>
          <strong>{{ dailyReview.conceptTotal }}<small>个</small></strong>
          <p>昨天学过 · 曲线到期 · 习题曾错</p>
          <span class="stat-icon">✦</span>
        </article>
      </section>

      <div class="dashboard-grid">
        <section class="card today-card">
          <div class="section-head">
            <div>
              <p class="eyebrow">DAILY REVIEW</p>
              <h2 class="section-title">今天回顾什么</h2>
            </div>
            <router-link to="/concepts" class="text-link">概念知识 →</router-link>
          </div>

          <div v-if="!hasReview" class="empty">
            <span class="empty-icon">✓</span>
            <strong>今天没有需要回顾的内容</strong>
            <p class="small">
              学过讲义、做过概念练习或加入生词后，这里会按艾宾浩斯曲线推送回顾。
            </p>
            <el-button @click="router.push('/concepts')">去概念知识</el-button>
          </div>

          <template v-else>
            <div v-if="concepts.length" class="review-section">
              <div class="review-section-head">
                <h3>概念知识回顾</h3>
                <span>
                  {{ dailyReview.conceptTotal }} 个知识点
                  <template v-if="dailyReview.conceptTotal > concepts.length">
                    · 展示前 {{ concepts.length }} 个
                  </template>
                </span>
              </div>
              <div class="review-list">
                <article v-for="(item, index) in concepts" :key="item.nodeId" class="review-row">
                  <div class="review-index">{{ String(index + 1).padStart(2, '0') }}</div>
                  <div class="task-icon concept">
                    <el-icon><Reading /></el-icon>
                  </div>
                  <div class="review-main">
                    <div class="review-title-line">
                      <h3>{{ item.name }}</h3>
                      <div class="review-reasons">
                        <span
                          v-for="reason in item.reasons"
                          :key="reason"
                          class="pill"
                          :class="reasonClass(reason)"
                        >
                          {{ reasonLabel(reason, item) }}
                        </span>
                      </div>
                    </div>
                    <p class="review-summary">
                      {{ item.summary || '回顾讲义里的关键规则和易错点。' }}
                    </p>
                    <div class="review-meta">
                      <template v-if="item.lastStudiedOn">
                        <span>上次学习 {{ fmtDate(item.lastStudiedOn) }}</span>
                        <span class="meta-dot">·</span>
                      </template>
                      <template v-if="item.nextReviewOn">
                        <span>下次回顾 {{ fmtDate(item.nextReviewOn) }}</span>
                      </template>
                      <template v-if="item.wrongSubPoints.length">
                        <span class="meta-dot">·</span>
                        <span>易错点：{{ item.wrongSubPoints.join('、') }}</span>
                      </template>
                    </div>
                  </div>
                  <div class="review-actions">
                    <el-button size="small" plain @click="openConceptPractice(item)">
                      要点练习
                    </el-button>
                    <el-button size="small" type="primary" @click="openConcept(item)">
                      回顾讲义
                    </el-button>
                  </div>
                </article>
              </div>
            </div>

            <div class="vocab-review-section">
              <div class="review-section-head">
                <div class="vocab-title">
                  <h3>生词本 · 即将遗忘</h3>
                  <span>
                    到期 {{ vocab?.dueCount ?? 0 }} · 24 小时内 {{ vocab?.upcomingCount ?? 0 }}
                  </span>
                </div>
                <el-button
                  v-if="vocabPending > 0 || (vocab?.cards.length ?? 0) > 0"
                  size="small"
                  type="primary"
                  plain
                  @click="openReview"
                >
                  去复习
                </el-button>
              </div>
              <div v-if="vocab && vocab.cards.length" class="vocab-preview">
                <button
                  v-for="card in vocab.cards"
                  :key="card.userVocabId"
                  type="button"
                  class="vocab-chip"
                  @click="openReview"
                >
                  <div class="vocab-chip-head">
                    <strong>{{ card.lemma }}</strong>
                    <span
                      class="vocab-due"
                      :class="{ overdue: vocabDueLabel(card) === '已到期' }"
                    >
                      {{ vocabDueLabel(card) }}
                    </span>
                  </div>
                  <p>{{ card.definitionZh || card.definitionEn || '暂无释义' }}</p>
                </button>
              </div>
              <p v-else class="vocab-empty">生词本暂时没有到期或即将遗忘的单词。</p>
            </div>
          </template>
        </section>

        <aside class="side-column">
          <section class="focus-card">
            <p class="focus-kicker">NEXT BEST REVIEW</p>
            <template v-if="nextConcept">
              <span class="focus-type">概念回顾</span>
              <h2>{{ nextConcept.name }}</h2>
              <p>{{ nextConcept.summary || '打开讲义，把昨天学过或即将遗忘的要点再看一遍。' }}</p>
              <div class="focus-meta">
                <span>{{ focusReasonText }}</span>
              </div>
              <el-button type="primary" size="large" round @click="openConcept(nextConcept)">
                回顾讲义
              </el-button>
            </template>
            <template v-else-if="vocabPending > 0">
              <span class="focus-type">词汇复习</span>
              <h2>复习 {{ vocabPending }} 个即将遗忘的单词</h2>
              <p>
                按艾宾浩斯间隔把到期未复习和 24 小时内即将遗忘的词推给你，先回忆再看答案。
              </p>
              <div class="focus-meta">
                <span>到期 {{ vocab?.dueCount ?? 0 }}</span>
                <span class="dot" />
                <span>24 小时内 {{ vocab?.upcomingCount ?? 0 }}</span>
              </div>
              <el-button type="primary" size="large" round @click="openReview">
                去复习
              </el-button>
            </template>
            <template v-else>
              <span class="focus-type">ALL CLEAR</span>
              <h2>今天没有待回顾内容。</h2>
              <p>可以去概念知识读一篇新讲义，或者去生词本积累一些新词。</p>
              <el-button type="primary" size="large" round @click="router.push('/concepts')">
                去概念知识
              </el-button>
            </template>
          </section>

          <section class="card radar-card">
            <div class="section-head compact">
              <div>
                <p class="eyebrow">SKILL SNAPSHOT</p>
                <h2 class="section-title small-title">能力分布</h2>
              </div>
            </div>
            <VChart :option="skillOption" autoresize class="radar-chart" />
            <div class="skill-list">
              <div v-for="skill in skills" :key="skill.key" class="skill-row">
                <div class="skill-row-head">
                  <span>{{ skill.label }}</span>
                  <strong>{{ Math.round(skill.value) }}</strong>
                </div>
                <div class="skill-track"><span :style="{ width: `${skill.value}%` }" /></div>
                <p>{{ skill.note }}</p>
              </div>
            </div>
          </section>
        </aside>
      </div>

      <section class="bottom-strip">
        <div class="bottom-copy">
          <p class="eyebrow">A SMALL RULE</p>
          <h2>先让快忘掉的回来，再继续学新的。</h2>
        </div>
        <div class="bottom-links">
          <router-link to="/concepts" class="quick-link">概念知识 <span>→</span></router-link>
          <router-link to="/vocabulary" class="quick-link">生词本 <span>→</span></router-link>
          <router-link to="/review" class="quick-link">
            复习 {{ vocabPending }} 个词 <span>→</span>
          </router-link>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped>
.loading-grid {
  padding: 20px;
}

.hero {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 30px;
  margin-bottom: 28px;
}

.hero-title {
  font-family: var(--font-reading);
  font-size: clamp(36px, 4.5vw, 58px);
  font-weight: 500;
  letter-spacing: -0.05em;
  line-height: 1.03;
}

.hero-sub {
  max-width: 640px;
  margin-top: 12px;
  color: var(--muted);
  font-size: 13px;
  line-height: 1.7;
}

.hero-side {
  flex: 0 0 250px;
}

.day-progress {
  padding: 15px 17px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: color-mix(in srgb, var(--surface) 68%, transparent);
}

.day-progress-head {
  display: flex;
  justify-content: space-between;
  color: var(--muted);
  font-size: 11px;
}

.day-progress-head strong {
  color: var(--ink);
  font-family: var(--font-mono);
  font-size: 11px;
}

.review-summary-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  margin-top: 9px;
}

.review-summary-grid > div {
  padding: 8px 10px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
}

.review-summary-grid span {
  display: block;
  color: var(--faint);
  font-size: 9px;
}

.review-summary-grid strong {
  display: block;
  margin-top: 2px;
  color: var(--green);
  font-family: var(--font-reading);
  font-size: 20px;
  font-weight: 600;
  line-height: 1.1;
}

.day-progress-note {
  display: block;
  margin-top: 8px;
  color: var(--faint);
  font-size: 10px;
  line-height: 1.5;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
  margin-bottom: 22px;
}

.stat-card {
  position: relative;
  overflow: hidden;
  padding: 17px 18px 15px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface);
  box-shadow: var(--shadow-sm);
}

.stat-label {
  color: var(--muted);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.1em;
  text-transform: uppercase;
}

.stat-card strong {
  display: block;
  margin-top: 5px;
  font-family: var(--font-reading);
  font-size: 30px;
  font-weight: 600;
  letter-spacing: -0.03em;
  line-height: 1.1;
}

.stat-card strong small {
  margin-left: 3px;
  color: var(--muted);
  font-family: var(--font-ui);
  font-size: 11px;
  font-weight: 500;
  letter-spacing: 0;
}

.stat-card p {
  margin-top: 5px;
  color: var(--faint);
  font-size: 10px;
}

.stat-icon {
  position: absolute;
  top: 14px;
  right: 15px;
  color: #b5c9bc;
  font-family: var(--font-reading);
  font-size: 19px;
}

.dashboard-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(300px, 0.85fr);
  gap: 20px;
}

.today-card {
  padding: 24px;
}

.text-link {
  color: var(--green);
  font-size: 11px;
  font-weight: 700;
}

.review-section {
  margin-top: 4px;
}

.review-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 0 8px;
  border-top: 1px solid var(--line);
}

.review-section-head h3 {
  margin: 0;
  color: var(--ink);
  font-size: 13px;
  font-weight: 600;
}

.review-section-head > span,
.vocab-title > span {
  color: var(--faint);
  font-size: 10px;
}

.review-list {
  display: grid;
}

.review-row {
  display: grid;
  grid-template-columns: 26px 40px minmax(0, 1fr) auto;
  gap: 12px;
  align-items: start;
  padding: 16px 0;
  border-top: 1px solid var(--line);
}

.review-row:first-child {
  border-top: 0;
}

.review-index {
  padding-top: 12px;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
}

.task-icon {
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  margin-top: 1px;
  border-radius: 11px;
  background: var(--surface-3);
  color: var(--green);
  font-size: 17px;
}

.task-icon.concept {
  background: var(--green-soft);
  color: var(--green);
}

.review-title-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.review-title-line h3 {
  margin: 0;
  color: var(--ink);
  font-size: 14px;
  font-weight: 600;
}

.review-reasons {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.review-reasons .pill {
  min-height: 22px;
  padding: 2px 8px;
  font-size: 10px;
}

.review-summary {
  display: -webkit-box;
  margin-top: 5px;
  overflow: hidden;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.6;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.review-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-top: 6px;
  color: var(--faint);
  font-size: 10px;
}

.meta-dot {
  color: var(--line-strong);
}

.review-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  padding-top: 3px;
}

.vocab-review-section {
  margin-top: 20px;
  padding-top: 4px;
  border-top: 1px solid var(--line);
}

.vocab-review-section .review-section-head {
  border-top: 0;
  padding-top: 8px;
}

.vocab-title {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 8px;
}

.vocab-preview {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
  gap: 8px;
  margin-top: 10px;
}

.vocab-chip {
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: 11px;
  background: var(--surface-2);
  color: inherit;
  cursor: pointer;
  text-align: left;
  transition: 150ms ease;
}

.vocab-chip:hover {
  border-color: var(--green-2);
  background: var(--surface);
}

.vocab-chip-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.vocab-chip-head strong {
  color: var(--ink);
  font-family: var(--font-reading);
  font-size: 16px;
  font-weight: 600;
}

.vocab-due {
  color: var(--amber-text);
  font-size: 9px;
  font-weight: 700;
  white-space: nowrap;
}

.vocab-due.overdue {
  color: var(--rose);
}

.vocab-chip p {
  display: -webkit-box;
  margin-top: 4px;
  overflow: hidden;
  color: var(--muted);
  font-size: 10px;
  line-height: 1.5;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.vocab-empty {
  margin-top: 10px;
  color: var(--faint);
  font-size: 11px;
}

.side-column {
  display: grid;
  gap: 20px;
  align-content: start;
}

.focus-card {
  padding: 26px;
  border-radius: var(--radius);
  border: 1px solid var(--hero-ring);
  background:
    radial-gradient(circle at 90% 10%, var(--hero-glow), transparent 38%),
    linear-gradient(150deg, var(--hero-1), var(--hero-2));
  color: var(--hero-ink);
  box-shadow: var(--shadow-md);
}

.focus-kicker {
  color: var(--hero-kicker);
  font-size: 9px;
  font-weight: 800;
  letter-spacing: 0.18em;
}

.focus-type {
  display: inline-block;
  margin-top: 26px;
  padding: 3px 8px;
  border: 1px solid rgb(255 255 255 / 18%);
  border-radius: 999px;
  color: var(--hero-chip);
  font-size: 9px;
  letter-spacing: 0.08em;
}

.focus-card h2 {
  margin-top: 10px;
  font-family: var(--font-reading);
  font-size: 27px;
  font-weight: 500;
  letter-spacing: -0.03em;
  line-height: 1.15;
}

.focus-card p {
  margin-top: 9px;
  color: rgb(238 245 239 / 62%);
  font-size: 11px;
  line-height: 1.7;
}

.focus-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin: 15px 0 20px;
  color: rgb(238 245 239 / 45%);
  font-size: 10px;
}

.focus-meta .dot {
  background: rgb(238 245 239 / 30%);
}

.radar-card {
  padding: 22px;
}

.compact {
  margin-bottom: 0;
}

.small-title {
  font-size: 19px;
}

.radar-chart {
  height: 210px;
  margin: 0 -8px;
}

.skill-list {
  display: grid;
  gap: 10px;
  margin-top: 4px;
}

.skill-row-head {
  display: flex;
  justify-content: space-between;
  color: var(--ink-soft);
  font-size: 11px;
}

.skill-row-head strong {
  color: var(--green);
  font-family: var(--font-mono);
  font-size: 10px;
}

.skill-track {
  height: 4px;
  margin-top: 4px;
  overflow: hidden;
  border-radius: 99px;
  background: var(--surface-3);
}

.skill-track span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, var(--green-2), #92b9a0);
}

.skill-row p {
  margin-top: 3px;
  color: var(--faint);
  font-size: 9px;
}

.bottom-strip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 30px;
  margin-top: 22px;
  padding: 22px 26px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: color-mix(in srgb, var(--surface) 55%, transparent);
}

.bottom-copy h2 {
  max-width: 720px;
  margin-top: 4px;
  font-family: var(--font-reading);
  font-size: 21px;
  font-weight: 500;
  letter-spacing: -0.02em;
}

.bottom-links {
  display: flex;
  flex-wrap: wrap;
  gap: 9px;
}

.quick-link {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--surface);
  color: var(--ink-soft);
  font-size: 10px;
  font-weight: 600;
  white-space: nowrap;
}

.quick-link span {
  color: var(--green);
}

.quick-link:hover {
  border-color: var(--green-2);
}

@media (max-width: 1180px) {
  .dashboard-grid {
    grid-template-columns: 1fr;
  }

  .side-column {
    grid-template-columns: 1fr 1fr;
  }
}

@media (max-width: 900px) {
  .hero {
    align-items: flex-start;
    flex-direction: column;
  }

  .hero-side {
    width: 100%;
  }

  .stats-grid {
    grid-template-columns: 1fr 1fr;
  }

  .bottom-strip {
    align-items: flex-start;
    flex-direction: column;
  }
}

@media (max-width: 640px) {
  .side-column {
    grid-template-columns: 1fr;
  }

  .review-row {
    grid-template-columns: 34px minmax(0, 1fr);
  }

  .review-index {
    display: none;
  }

  .review-actions {
    grid-column: 2;
    padding-top: 0;
  }

  .today-card {
    padding: 18px;
  }
}
</style>
