<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { ElMessage } from 'element-plus'
import { ArrowRight, RefreshRight } from '@element-plus/icons-vue'
import { wordFormApi } from '@/api'
import { errorMessage } from '@/utils/error'
import type {
  WordFormCategoryCode,
  WordFormCategoryStat,
  WordFormMode,
  WordFormOverview,
} from '@/types/api'

const router = useRouter()

const LEVEL_KEY = 'wordform.level'
const COUNT_KEY = 'wordform.count'
const countOptions = [10, 20, 30]

const overview = ref<WordFormOverview | null>(null)
const loading = ref(true)
const error = ref('')
const level = ref<number | null>(readStoredLevel())
const count = ref<number>(readStoredCount())
const starting = ref('')

const levelOptions = computed(() => {
  const total = overview.value?.levels.reduce((sum, item) => sum + item.itemCount, 0) ?? 0
  return [
    { value: null as number | null, label: '全部', itemCount: total },
    ...(overview.value?.levels ?? []).map((item) => ({
      value: item.value as number | null,
      label: item.label,
      itemCount: item.itemCount,
    })),
  ]
})

const groups = computed(() => {
  const map = new Map<string, WordFormCategoryStat[]>()
  for (const category of overview.value?.categories ?? []) {
    const list = map.get(category.group) ?? []
    list.push(category)
    map.set(category.group, list)
  }
  const order = new Map([
    ['名词', 0],
    ['动词', 1],
    ['形容词与副词', 2],
  ])
  return Array.from(map, ([label, categories]) => ({ label, categories })).sort(
    (left, right) => (order.get(left.label) ?? 99) - (order.get(right.label) ?? 99),
  )
})

function readStoredLevel(): number | null {
  const raw = localStorage.getItem(LEVEL_KEY)
  if (raw === '1' || raw === '2' || raw === '3') return Number(raw)
  return null
}

function readStoredCount(): number {
  const raw = Number(localStorage.getItem(COUNT_KEY))
  return countOptions.includes(raw) ? raw : 10
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    overview.value = await wordFormApi.overview(level.value)
  } catch (err) {
    overview.value = null
    error.value = errorMessage(err, '加载词形训练失败')
  } finally {
    loading.value = false
  }
}

function selectLevel(value: number | null) {
  if (level.value === value) return
  level.value = value
  localStorage.setItem(LEVEL_KEY, value == null ? 'all' : String(value))
  load()
}

function selectCount(value: number) {
  if (count.value === value) return
  count.value = value
  localStorage.setItem(COUNT_KEY, String(value))
}

async function start(mode: WordFormMode, category?: WordFormCategoryCode) {
  if (starting.value) return
  starting.value = category ?? mode
  try {
    const response = await wordFormApi.start({
      mode,
      category: category ?? null,
      level: level.value,
      count: count.value,
    })
    if (response.totalQuestions < count.value) {
      ElMessage.info(`当前范围只有 ${response.totalQuestions} 题，本轮按实际题量开始`)
    }
    router.push({ name: 'word-form-practice', params: { sessionId: response.sessionId } })
  } catch (err) {
    ElMessage.error(errorMessage(err, '开始练习失败'))
  } finally {
    starting.value = ''
  }
}

function resume() {
  const unfinished = overview.value?.unfinished
  if (unfinished) {
    router.push({ name: 'word-form-practice', params: { sessionId: unfinished.id } })
  }
}

function openSession(sessionId: number) {
  router.push({ name: 'word-form-practice', params: { sessionId } })
}

function accuracyLabel(category: WordFormCategoryStat): string {
  return category.answeredCount === 0 ? '未练' : `${category.accuracy}%`
}

function fmtDate(value: string): string {
  return dayjs(value).format('MM-DD HH:mm')
}

onMounted(load)
</script>

<template>
  <div class="page word-form-page">
    <header class="page-header">
      <p class="eyebrow">WORD FORMS</p>
      <h1 class="page-title">词形变化训练</h1>
      <p class="page-sub">
        名词复数、动词变形、比较级与词性转换。题库由本地离线词库派生，逐题即时判分，错题自动收集。
      </p>
    </header>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="8" />
    </div>

    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <el-button @click="load">重试</el-button>
    </div>

    <template v-else-if="overview">
      <div class="stat-grid">
        <div class="stat-card card">
          <span>累计答题</span>
          <strong>{{ overview.answeredCount }}</strong>
          <small>当前难度范围</small>
        </div>
        <div class="stat-card card">
          <span>总正确率</span>
          <strong>{{ overview.accuracy }}<em>%</em></strong>
          <small>{{ overview.correctCount }} 题答对</small>
        </div>
        <div class="stat-card card">
          <span>错题本</span>
          <strong>{{ overview.mistakeCount }}</strong>
          <small>连续答对 2 次移出</small>
        </div>
        <div class="stat-card card">
          <span>今日已练</span>
          <strong>{{ overview.todayAnswered }}</strong>
          <small>今天累计作答</small>
        </div>
      </div>

      <button
        v-if="overview.unfinished"
        type="button"
        class="resume-bar card"
        @click="resume"
      >
        <span class="resume-icon"><el-icon><RefreshRight /></el-icon></span>
        <span class="resume-copy">
          <strong>继续上次练习</strong>
          <small>
            {{ overview.unfinished.modeLabel }}
            <template v-if="overview.unfinished.categoryLabel">
              · {{ overview.unfinished.categoryLabel }}
            </template>
            <template
              v-if="
                overview.unfinished.totalQuestions - overview.unfinished.answeredCount > 0
              "
            >
              · 还剩
              {{ overview.unfinished.totalQuestions - overview.unfinished.answeredCount }} 题
            </template>
            <template v-else> · 已完成，查看结果</template>
          </small>
        </span>
        <el-icon class="resume-arrow"><ArrowRight /></el-icon>
      </button>

      <div class="toolbar card">
        <div class="toolbar-group">
          <span class="toolbar-label">难度</span>
          <button
            v-for="option in levelOptions"
            :key="String(option.value)"
            type="button"
            class="chip"
            :class="{ active: level === option.value }"
            @click="selectLevel(option.value)"
          >
            {{ option.label }}
            <em>{{ option.itemCount }}</em>
          </button>
        </div>
        <div class="toolbar-group">
          <span class="toolbar-label">本轮题量</span>
          <button
            v-for="option in countOptions"
            :key="option"
            type="button"
            class="chip"
            :class="{ active: count === option }"
            @click="selectCount(option)"
          >
            {{ option }}
          </button>
        </div>
      </div>

      <div class="mode-grid">
        <button
          type="button"
          class="mode-card card mixed"
          :disabled="!overview.totalItems || starting === 'MIXED'"
          @click="start('MIXED')"
        >
          <span class="mode-kicker">MIXED</span>
          <strong>综合训练</strong>
          <span class="mode-desc">跨分类均匀抽题，检验看到单词时的第一反应。</span>
          <span class="mode-action">
            {{ starting === 'MIXED' ? '正在抽题…' : `开始 ${count} 题` }}
            <el-icon><ArrowRight /></el-icon>
          </span>
        </button>

        <button
          type="button"
          class="mode-card card mistakes"
          :disabled="overview.mistakeCount === 0 || starting === 'MISTAKE'"
          @click="start('MISTAKE')"
        >
          <span class="mode-kicker">MISTAKES</span>
          <strong>错题重练</strong>
          <span class="mode-desc">
            {{
              overview.mistakeCount
                ? `错题本里有 ${overview.mistakeCount} 题，连续答对 2 次自动移出。`
                : '还没有错题。先去专项或综合训练里练一轮。'
            }}
          </span>
          <span class="mode-action">
            {{ starting === 'MISTAKE' ? '正在抽题…' : '开始重练' }}
            <el-icon><ArrowRight /></el-icon>
          </span>
        </button>
      </div>

      <section v-for="group in groups" :key="group.label" class="category-section">
        <div class="section-head">
          <h2>{{ group.label }}</h2>
          <span>{{ group.categories.length }} 类</span>
        </div>
        <div class="category-grid">
          <button
            v-for="category in group.categories"
            :key="category.code"
            type="button"
            class="category-card card"
            :class="{ disabled: category.itemCount === 0 }"
            :disabled="category.itemCount === 0 || Boolean(starting)"
            @click="start('CATEGORY', category.code)"
          >
            <span class="category-top">
              <strong>{{ category.label }}</strong>
              <span class="category-count">{{ category.itemCount }} 题</span>
            </span>
            <span class="category-desc">{{ category.description }}</span>
            <span class="category-meta">
              <span>
                正确率
                <strong>{{ accuracyLabel(category) }}</strong>
              </span>
              <span>
                错题
                <strong :class="{ warning: category.mistakeCount > 0 }">
                  {{ category.mistakeCount }}
                </strong>
              </span>
            </span>
            <span class="category-action">
              {{ category.itemCount === 0 ? '该难度暂无题目' : '开始练习' }}
              <el-icon v-if="category.itemCount > 0"><ArrowRight /></el-icon>
            </span>
          </button>
        </div>
      </section>

      <section v-if="overview.recentSessions.length" class="recent-section">
        <div class="section-head">
          <h2>最近练习</h2>
          <span>最近 {{ overview.recentSessions.length }} 次</span>
        </div>
        <div class="recent-list">
          <button
            v-for="session in overview.recentSessions"
            :key="session.id"
            type="button"
            class="recent-row card"
            @click="openSession(session.id)"
          >
            <span class="recent-main">
              <span class="pill">{{ session.modeLabel }}</span>
              <strong>
                {{ session.categoryLabel || session.modeLabel }}
              </strong>
              <small>{{ session.totalQuestions }} 题 · {{ fmtDate(session.createdAt) }}</small>
            </span>
            <span class="recent-score">
              <strong>{{ session.percent }}<em>%</em></strong>
              <small>{{ session.correctCount }} / {{ session.totalQuestions }}</small>
            </span>
          </button>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped>
.word-form-page {
  max-width: 1080px;
  margin: 0 auto;
}

.page-sub {
  max-width: 720px;
  margin-top: 10px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.8;
}

.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-top: 22px;
}

.stat-card {
  display: grid;
  gap: 3px;
  padding: 16px 18px;
}

.stat-card > span {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

.stat-card strong {
  color: var(--ink);
  font-family: var(--font-reading);
  font-size: 30px;
  font-weight: 600;
  letter-spacing: -0.03em;
  line-height: 1.1;
}

.stat-card strong em {
  color: var(--muted);
  font-size: 14px;
  font-style: normal;
}

.stat-card small {
  color: var(--faint);
  font-size: 10px;
}

.resume-bar {
  display: flex;
  align-items: center;
  gap: 14px;
  width: 100%;
  margin-top: 14px;
  padding: 14px 18px;
  border-color: var(--green-line);
  background: var(--green-soft);
  color: var(--ink);
  text-align: left;
  cursor: pointer;
}

.resume-icon {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: var(--surface);
  color: var(--green);
}

.resume-copy {
  display: grid;
  gap: 2px;
  min-width: 0;
  flex: 1;
}

.resume-copy strong {
  font-size: 12px;
}

.resume-copy small {
  color: var(--muted);
  font-size: 10px;
}

.resume-arrow {
  color: var(--green);
}

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 14px;
  margin-top: 18px;
  padding: 12px 16px;
}

.toolbar-group {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.toolbar-label {
  margin-right: 4px;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.08em;
}

.chip {
  display: inline-flex;
  align-items: baseline;
  gap: 4px;
  padding: 5px 10px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--surface);
  color: var(--muted);
  font-size: 10px;
  cursor: pointer;
  transition: 150ms ease;
}

.chip em {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 8px;
  font-style: normal;
}

.chip:hover {
  border-color: var(--green-2);
  color: var(--green);
}

.chip.active {
  border-color: var(--green);
  background: var(--green-soft);
  color: var(--green);
}

.mode-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin-top: 18px;
}

.mode-card {
  display: grid;
  gap: 6px;
  padding: 20px 22px;
  text-align: left;
  cursor: pointer;
  transition: 160ms ease;
}

.mode-card:hover:not(:disabled) {
  border-color: var(--green-2);
  box-shadow: var(--shadow-sm);
  transform: translateY(-1px);
}

.mode-card:disabled {
  cursor: not-allowed;
  opacity: 0.65;
}

.mode-kicker {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.14em;
}

.mode-card strong {
  font-family: var(--font-reading);
  font-size: 22px;
  font-weight: 600;
  letter-spacing: -0.02em;
}

.mode-desc {
  max-width: 420px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.7;
}

.mode-action {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-top: 8px;
  color: var(--green);
  font-size: 11px;
  font-weight: 600;
}

.mode-card.mixed {
  background:
    radial-gradient(circle at 100% 0%, var(--green-soft), transparent 55%),
    var(--surface);
}

.mode-card.mistakes {
  background:
    radial-gradient(circle at 100% 0%, var(--amber-soft), transparent 55%),
    var(--surface);
}

.category-section,
.recent-section {
  margin-top: 30px;
}

.section-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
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

.category-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}

.category-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 16px 18px;
  text-align: left;
  cursor: pointer;
  transition: 160ms ease;
}

.category-card:hover:not(:disabled) {
  border-color: var(--green-2);
  box-shadow: var(--shadow-sm);
  transform: translateY(-1px);
}

.category-card:disabled {
  cursor: not-allowed;
  opacity: 0.55;
}

.category-top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.category-top strong {
  font-family: var(--font-reading);
  font-size: 17px;
  font-weight: 600;
  letter-spacing: -0.01em;
}

.category-count {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
  white-space: nowrap;
}

.category-desc {
  min-height: 30px;
  color: var(--muted);
  font-size: 10.5px;
  line-height: 1.55;
}

.category-meta {
  display: flex;
  gap: 16px;
  padding-top: 8px;
  border-top: 1px dashed var(--line);
  color: var(--faint);
  font-size: 9px;
}

.category-meta strong {
  margin-left: 4px;
  color: var(--ink);
  font-family: var(--font-mono);
  font-size: 10px;
}

.category-meta strong.warning {
  color: var(--amber-text);
}

.category-action {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: auto;
  padding-top: 4px;
  color: var(--green);
  font-size: 10px;
  font-weight: 600;
}

.recent-list {
  display: grid;
  gap: 8px;
}

.recent-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  padding: 12px 16px;
  text-align: left;
  cursor: pointer;
  transition: 150ms ease;
}

.recent-row:hover {
  border-color: var(--green-2);
}

.recent-main {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  min-width: 0;
}

.recent-main strong {
  font-size: 12px;
}

.recent-main small {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
}

.recent-score {
  display: grid;
  justify-items: end;
  white-space: nowrap;
}

.recent-score strong {
  color: var(--green);
  font-family: var(--font-reading);
  font-size: 20px;
  font-weight: 600;
}

.recent-score em {
  font-size: 10px;
  font-style: normal;
}

.recent-score small {
  color: var(--faint);
  font-size: 9px;
}

@media (max-width: 900px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .category-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .mode-grid,
  .category-grid {
    grid-template-columns: 1fr;
  }

  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .recent-row {
    align-items: flex-start;
    flex-direction: column;
  }

  .recent-score {
    justify-items: start;
  }
}
</style>
