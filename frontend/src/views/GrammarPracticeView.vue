<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowLeft, ArrowRight, Lock } from '@element-plus/icons-vue'
import { grammarApi } from '@/api'
import { errorMessage } from '@/utils/error'
import type { PaperListResponse, PaperSummary } from '@/types/api'

const PASS_SCORE = 80
const PAPER_TIERS = 3
/** Target composition shown before generation; READY papers use their stored metrics. */
const TARGET_PROFILE: Record<number, [number, number, number]> = {
  1: [8, 4, 0],
  2: [3, 6, 3],
  3: [0, 4, 8],
}

const route = useRoute()
const router = useRouter()
const data = ref<PaperListResponse | null>(null)
const loading = ref(true)
const error = ref('')

const masteredNode = computed(() => data.value?.topic.status === 'MASTERED')
const passedCount = computed(() => data.value?.papers.filter((paper) => paper.passed).length ?? 0)

function load(slug: string) {
  loading.value = true
  error.value = ''
  data.value = null
  grammarApi
    .papers(slug)
    .then((response) => {
      data.value = response
    })
    .catch((err) => {
      error.value = errorMessage(err, '加载试卷列表失败')
    })
    .finally(() => {
      loading.value = false
    })
}

function composition(paper: PaperSummary) {
  const [basic, medium, complex] = paper.status === 'READY' && paper.questionCount > 0
    ? [paper.basicCount, paper.mediumCount, paper.complexCount]
    : TARGET_PROFILE[paper.tier] ?? [0, 0, 0]
  return `基础 ${basic} · 中等 ${medium} · 复杂 ${complex}`
}

function questionCount(paper: PaperSummary) {
  return paper.status === 'READY' ? paper.questionCount : paper.targetQuestionCount
}

function statusLabel(paper: PaperSummary) {
  if (!paper.unlocked) return '未解锁'
  if (paper.status === 'READY') return paper.passed ? '已通过' : '可开始'
  if (!data.value?.aiConfigured) return '需配置 AI'
  if (paper.status === 'PARTIAL') return '组卷中'
  return '待组卷'
}

function actionLabel(paper: PaperSummary) {
  if (!paper.unlocked) return '先通过上一卷'
  if (paper.status === 'READY') return paper.passed ? '再战本卷' : '开始做题'
  return data.value?.aiConfigured ? '开始组卷' : '需配置 AI'
}

function tierClass(tier: number) {
  return tier === 1 ? 'green' : tier === 2 ? 'blue' : 'amber'
}

function openPaper(paper: PaperSummary) {
  if (!data.value) return
  if (!paper.unlocked) {
    ElMessage.info(paper.lockedReason || `先通过上一张试卷（${PASS_SCORE} 分）后解锁`)
    return
  }
  if (paper.status !== 'READY' && !data.value.aiConfigured) {
    ElMessage.warning('需要先配置 AI 才能生成这张试卷')
    return
  }
  router.push({
    name: 'grammar-paper',
    params: { slug: data.value.topic.slug, paperId: paper.id },
  })
}

function goLesson() {
  if (data.value) {
    router.push(`/grammar/${data.value.topic.slug}/lesson`)
  } else {
    router.push('/grammar')
  }
}

watch(
  () => route.params.slug as string,
  (slug) => {
    if (slug) load(slug)
  },
  { immediate: true },
)
</script>

<template>
  <div class="page practice-page">
    <div class="practice-topbar">
      <button type="button" class="back-link" @click="goLesson">
        <el-icon><ArrowLeft /></el-icon> 返回讲义
      </button>
      <button type="button" class="link-btn" @click="router.push('/grammar')">语法地图</button>
    </div>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="8" />
    </div>
    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <el-button @click="load(route.params.slug as string)">重试</el-button>
    </div>

    <template v-else-if="data">
      <header class="practice-head">
        <div>
          <div class="practice-tags">
            <span class="pill green">{{ data.topic.cefrLevel }}</span>
            <span class="pill">{{ masteredNode ? '复习模式' : '语法闯关' }}</span>
            <span class="pill amber">{{ PAPER_TIERS }} 张试卷</span>
            <span class="pill blue">{{ passedCount }} / {{ PAPER_TIERS }} 已通过</span>
          </div>
          <h1>{{ data.topic.title }} · 闯关</h1>
          <p v-if="masteredNode">
            该节点已掌握：三张试卷都可以重做，成绩只升不降。
          </p>
          <p v-else>
            按基础卷 → 进阶卷 → 挑战卷逐档提升；每卷 12 题、100 分，{{ PASS_SCORE }} 分通过后解锁下一卷。
          </p>
        </div>
        <div class="mastery-box">
          <span>当前掌握度</span>
          <strong>{{ Math.round(data.topic.mastery) }}<small>%</small></strong>
          <div class="mastery-rule">
            {{ masteredNode ? '三卷已全部通过' : '三卷最好成绩的平均值' }}
          </div>
        </div>
      </header>

      <div v-if="!data.aiConfigured && data.papers.some((paper) => paper.status !== 'READY')" class="card ai-note">
        <div>
          <strong>AI 尚未配置</strong>
          <p>
            基础卷会使用内置题组成一张 3 题体验卷；进阶卷和挑战卷需要配置 AI 后自动组卷。
            试卷生成后会固定保存，重做使用同一张卷。
          </p>
        </div>
      </div>

      <section class="paper-grid">
        <article
          v-for="paper in data.papers"
          :key="paper.id"
          class="paper-card card"
          :class="{ locked: !paper.unlocked, passed: paper.passed, ready: paper.status === 'READY' }"
          tabindex="0"
          @click="openPaper(paper)"
          @keydown.enter="openPaper(paper)"
        >
          <div class="paper-top">
            <span class="paper-no">PAPER {{ String(paper.tier).padStart(2, '0') }}</span>
            <span class="pill" :class="tierClass(paper.tier)">{{ paper.title }}</span>
            <span class="paper-state">{{ statusLabel(paper) }}</span>
          </div>

          <h2>{{ paper.title }}</h2>
          <p class="paper-desc">
            {{ composition(paper) }}
            <span v-if="paper.source === 'SEED'"> · 内置体验卷</span>
          </p>

          <div class="paper-meta">
            <span>{{ questionCount(paper) }} 题</span>
            <span>{{ paper.totalPoints }} 分</span>
            <span v-if="paper.status === 'READY' && paper.hardWordCount">
              难词 {{ paper.hardWordCount }} 个
            </span>
            <span v-else-if="paper.status !== 'READY'">AI 组卷后统计难词</span>
          </div>

          <div class="paper-best">
            <template v-if="paper.bestScore != null">
              <span>最好成绩</span>
              <strong>{{ paper.bestScore }}</strong>
            </template>
            <template v-else-if="paper.unlocked">
              <span>还没有作答记录</span>
            </template>
            <template v-else>
              <span class="locked-reason"><el-icon><Lock /></el-icon> {{ paper.lockedReason }}</span>
            </template>
          </div>

          <div class="paper-action">
            <span>{{ actionLabel(paper) }}</span>
            <el-icon><ArrowRight /></el-icon>
          </div>
        </article>
      </section>

      <p class="paper-footnote">
        试卷生成后固定保存到数据库，不再改题；重做只是重复使用同一张卷。
        做错的题会保留在「最近错题」里，可以单独复盘。
      </p>
    </template>
  </div>
</template>

<style scoped>
.practice-page {
  max-width: 1040px;
  margin: 0 auto;
}

.practice-topbar {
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

.practice-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 30px;
  margin-bottom: 22px;
}

.practice-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin-bottom: 12px;
}

.practice-head h1 {
  font-family: var(--font-reading);
  font-size: clamp(26px, 3.4vw, 38px);
  font-weight: 500;
  letter-spacing: -0.04em;
  line-height: 1.1;
}

.practice-head > div > p {
  max-width: 680px;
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

.ai-note {
  display: flex;
  justify-content: space-between;
  gap: 18px;
  margin-bottom: 16px;
  padding: 16px 20px;
  border-color: var(--amber-line);
  background: var(--amber-soft);
}

.ai-note strong {
  color: var(--amber-text);
  font-size: 12px;
}

.ai-note p {
  margin-top: 4px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.65;
}

.paper-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.paper-card {
  display: flex;
  flex-direction: column;
  min-height: 250px;
  padding: 20px;
  cursor: pointer;
  transition: transform 0.18s ease, border-color 0.18s ease, box-shadow 0.18s ease;
}

.paper-card:hover,
.paper-card:focus-visible {
  border-color: var(--green-line);
  box-shadow: var(--shadow-sm);
  outline: none;
  transform: translateY(-2px);
}

.paper-card.locked {
  cursor: not-allowed;
  opacity: 0.62;
}

.paper-card.locked:hover {
  border-color: var(--line);
  box-shadow: none;
  transform: none;
}

.paper-card.passed {
  border-color: var(--green-line);
  background: linear-gradient(145deg, var(--green-3), var(--surface));
}

.paper-card.ready:not(.passed) {
  border-color: var(--line-strong);
}

.paper-top {
  display: flex;
  align-items: center;
  gap: 8px;
}

.paper-no {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.08em;
}

.paper-state {
  margin-left: auto;
  color: var(--faint);
  font-size: 9px;
}

.paper-card h2 {
  margin-top: 16px;
  font-family: var(--font-reading);
  font-size: 26px;
  font-weight: 600;
  letter-spacing: -0.02em;
}

.paper-desc {
  margin-top: 5px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.6;
}

.paper-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 12px;
  margin-top: 14px;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
}

.paper-best {
  display: flex;
  align-items: baseline;
  gap: 7px;
  margin-top: auto;
  padding-top: 18px;
  color: var(--muted);
  font-size: 10px;
}

.paper-best strong {
  color: var(--ink);
  font-family: var(--font-reading);
  font-size: 26px;
  font-weight: 600;
}

.locked-reason {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--faint);
  font-size: 10px;
  line-height: 1.5;
}

.paper-action {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--line);
  color: var(--green);
  font-size: 11px;
  font-weight: 600;
}

.paper-card.locked .paper-action {
  color: var(--faint);
}

.paper-footnote {
  margin-top: 18px;
  color: var(--faint);
  font-size: 10px;
  line-height: 1.7;
}

@media (max-width: 900px) {
  .paper-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 760px) {
  .practice-head {
    align-items: flex-start;
    flex-direction: column;
  }

  .mastery-box {
    width: 100%;
    text-align: left;
  }
}

@media (max-width: 560px) {
  .paper-grid {
    grid-template-columns: 1fr;
  }
}
</style>
