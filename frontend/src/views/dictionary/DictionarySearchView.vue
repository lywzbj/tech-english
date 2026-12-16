<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Search } from '@element-plus/icons-vue'
import { dictionaryApi } from '@/api'
import { errorMessage } from '@/utils/error'
import type { DictionarySuggestion } from '@/types/api'

const router = useRouter()

const query = ref('')
const suggestions = ref<DictionarySuggestion[]>([])
const loading = ref(false)
const error = ref('')
const activeIndex = ref(-1)
const searched = ref(false)
/** 当前联想结果对应的查询词，防止回车时误用上一次的候选。 */
const suggestedFor = ref('')

let debounceTimer: ReturnType<typeof setTimeout> | null = null
let requestSeq = 0

const hasQuery = computed(() => query.value.trim().length > 0)
const panelOpen = computed(() => hasQuery.value && (loading.value || searched.value))

const hotWords = [
  'database',
  'algorithm',
  'deploy',
  'latency',
  'resilience',
  'throughput',
  'refactor',
]

function displayPhonetic(item: DictionarySuggestion) {
  return item.phoneticUk || item.phoneticUs || ''
}

async function fetchSuggestions(text: string) {
  const seq = ++requestSeq
  try {
    const response = await dictionaryApi.suggest(text, 10)
    if (seq !== requestSeq) return
    suggestions.value = response.suggestions
    activeIndex.value = response.suggestions.length > 0 ? 0 : -1
    suggestedFor.value = text
    searched.value = true
  } catch (err) {
    if (seq !== requestSeq) return
    // 出错时收起候选面板，否则绝对定位的面板会把下方错误提示盖住。
    suggestions.value = []
    activeIndex.value = -1
    suggestedFor.value = ''
    searched.value = false
    error.value = errorMessage(err, '查询失败，请稍后重试')
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

watch(query, (value) => {
  if (debounceTimer) clearTimeout(debounceTimer)
  const text = value.trim()
  if (!text) {
    requestSeq += 1
    suggestions.value = []
    loading.value = false
    searched.value = false
    activeIndex.value = -1
    suggestedFor.value = ''
    error.value = ''
    return
  }
  // 输入变化时先清掉旧候选，短暂等待后再查本地库，避免每个按键都发请求。
  loading.value = true
  error.value = ''
  suggestions.value = []
  activeIndex.value = -1
  suggestedFor.value = ''
  searched.value = false
  debounceTimer = setTimeout(() => fetchSuggestions(text), 160)
})

function move(delta: number) {
  if (suggestions.value.length === 0) return
  const size = suggestions.value.length
  activeIndex.value =
    activeIndex.value < 0
      ? delta > 0
        ? 0
        : size - 1
      : (activeIndex.value + delta + size) % size
}

function openSuggestion(item: DictionarySuggestion) {
  router.push({ name: 'dictionary-word', params: { word: item.word } })
}

async function submit() {
  const text = query.value.trim()
  if (!text) return
  const picked =
    suggestedFor.value === text ? suggestions.value[activeIndex.value] : undefined
  if (picked) {
    openSuggestion(picked)
    return
  }

  // 候选还没回来（或按了回车但列表为空）时，直接按词头精确查询。
  loading.value = true
  error.value = ''
  try {
    const entry = await dictionaryApi.lookup(text)
    router.push({ name: 'dictionary-word', params: { word: entry.word } })
  } catch (err) {
    // 与联想失败一致：先收起面板，保证“没有找到”的提示可见。
    suggestions.value = []
    activeIndex.value = -1
    suggestedFor.value = ''
    searched.value = false
    error.value = errorMessage(err, '没有找到这个单词')
  } finally {
    loading.value = false
  }
}

function pickHotWord(word: string) {
  if (query.value === word) {
    loading.value = true
    fetchSuggestions(word)
    return
  }
  query.value = word
}

function clearSearch() {
  query.value = ''
}

onBeforeUnmount(() => {
  if (debounceTimer) clearTimeout(debounceTimer)
  requestSeq += 1
})
</script>

<template>
  <div class="page dictionary-home">
    <section class="hero">
      <p class="eyebrow">TECH ENGLISH · ONLINE + OFFLINE DICTIONARY</p>
      <h1 class="wordmark">
        查一个词<span class="accent">.</span>
      </h1>
      <p class="subtitle">
        默认使用有道在线词典，断网或在线未收录时自动回退本地离线词库。输入时即时联想，选中即可查看释义、英音与美音。
      </p>

      <div class="search-area">
        <div class="search-shell">
          <el-input
            v-model="query"
            class="search-input"
            placeholder="输入英文或中文单词…"
            clearable
            aria-label="查询单词"
            @keydown.down.prevent="move(1)"
            @keydown.up.prevent="move(-1)"
            @keydown.enter.prevent="submit"
            @keydown.esc="clearSearch"
          >
            <template #prefix>
              <el-icon><Search /></el-icon>
            </template>
          </el-input>
          <el-button
            class="search-button"
            type="primary"
            :loading="loading"
            @click="submit"
          >
            查询
          </el-button>
        </div>

        <div v-if="panelOpen" class="suggest-panel" role="listbox" aria-label="联想词条">
          <div class="panel-meta">
            <span>候选词</span>
            <span v-if="loading">检索中…</span>
            <span v-else>{{ suggestions.length }} 个结果</span>
          </div>

          <button
            v-for="(item, index) in suggestions"
            :key="item.id"
            type="button"
            class="suggestion-row"
            :class="{ active: index === activeIndex }"
            role="option"
            :aria-selected="index === activeIndex"
            @mousedown.prevent="openSuggestion(item)"
            @mouseenter="activeIndex = index"
          >
            <span class="candidate-main">
              <strong>{{ item.word }}</strong>
              <em v-if="displayPhonetic(item)">/{{ displayPhonetic(item) }}/</em>
            </span>
            <span v-if="item.brief" class="candidate-brief">{{ item.brief }}</span>
          </button>

          <div v-if="!loading && suggestions.length === 0" class="panel-empty">
            没有找到以「{{ query.trim() }}」开头的词条，按 Enter 精确查询试试。
          </div>
        </div>
      </div>

      <p v-if="error" class="search-error">{{ error }}</p>

      <div class="hot-words">
        <span class="hot-label">试试</span>
        <button
          v-for="word in hotWords"
          :key="word"
          type="button"
          @click="pickHotWord(word)"
        >
          {{ word }}
        </button>
      </div>
    </section>

    <section class="facts" aria-label="词库说明">
      <div>
        <strong>12 万+</strong>
        <span>离线兜底词条</span>
      </div>
      <div>
        <strong>在线优先</strong>
        <span>考纲 / 词形 / 短语 / 同义词</span>
      </div>
      <div>
        <strong>断网可用</strong>
        <span>自动回退本地词库</span>
      </div>
      <div>
        <strong>0 次 AI</strong>
        <span>纯词典查询</span>
      </div>
    </section>
  </div>
</template>

<style scoped>
.dictionary-home {
  position: relative;
  display: grid;
  justify-items: center;
  min-height: calc(100vh - var(--topbar-height) - 120px);
  padding-top: clamp(16px, 5vh, 64px);
}

/* 首页背景的一点绿色光晕，白天/夜间都跟随主题 token。 */
.dictionary-home::before {
  position: absolute;
  z-index: -1;
  top: -80px;
  left: 50%;
  width: min(760px, 90vw);
  height: 420px;
  border-radius: 50%;
  background: radial-gradient(circle, var(--hero-glow), transparent 68%);
  content: '';
  opacity: 0.7;
  transform: translateX(-50%);
  pointer-events: none;
}

.hero {
  width: min(820px, 100%);
  text-align: center;
}

.wordmark {
  margin-top: 2px;
  font-family: var(--font-reading);
  font-size: clamp(46px, 7vw, 76px);
  font-weight: 600;
  letter-spacing: -0.055em;
  line-height: 0.98;
}

.wordmark .accent {
  color: var(--green);
}

.subtitle {
  max-width: 560px;
  margin: 18px auto 0;
  color: var(--muted);
  font-size: 14px;
  line-height: 1.75;
}

.search-area {
  position: relative;
  z-index: 5;
  margin-top: 34px;
}

.search-shell {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 8px 8px 18px;
  border: 1px solid var(--line-strong);
  border-radius: 20px;
  background: var(--surface);
  box-shadow: var(--shadow-md);
  transition: border-color 160ms ease, box-shadow 160ms ease;
}

.search-shell:focus-within {
  border-color: var(--green-2);
  box-shadow: 0 0 0 4px var(--green-soft), var(--shadow-md);
}

.search-input {
  min-width: 0;
  flex: 1;
}

.search-input :deep(.el-input__wrapper) {
  padding: 0;
  background: transparent;
  box-shadow: none;
}

.search-input :deep(.el-input__inner) {
  height: 48px;
  font-size: 17px;
}

.search-input :deep(.el-input__prefix) {
  color: var(--faint);
  font-size: 18px;
}

.search-button {
  height: 48px;
  padding-inline: 28px;
  border-radius: 14px;
  font-size: 15px;
}

.suggest-panel {
  position: absolute;
  top: calc(100% + 10px);
  right: 0;
  left: 0;
  max-height: 420px;
  overflow-y: auto;
  border: 1px solid var(--line);
  border-radius: 18px;
  background: var(--surface);
  box-shadow: var(--shadow-md);
  text-align: left;
}

.panel-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 18px;
  border-bottom: 1px solid var(--line);
  color: var(--faint);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.12em;
  text-transform: uppercase;
}

.suggestion-row {
  display: grid;
  grid-template-columns: minmax(140px, 0.95fr) minmax(0, 1.6fr);
  align-items: center;
  gap: 18px;
  width: 100%;
  padding: 12px 18px;
  border: 0;
  border-bottom: 1px solid var(--line);
  background: transparent;
  color: var(--ink);
  cursor: pointer;
  text-align: left;
  transition: background 120ms ease;
}

.suggestion-row:last-of-type {
  border-bottom: 0;
}

.suggestion-row:hover,
.suggestion-row.active {
  background: var(--green-soft);
}

.candidate-main {
  display: flex;
  align-items: baseline;
  gap: 10px;
  min-width: 0;
}

.candidate-main strong {
  overflow: hidden;
  font-family: var(--font-reading);
  font-size: 19px;
  font-weight: 600;
  letter-spacing: -0.01em;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.candidate-main em {
  color: var(--green-2);
  font-family: var(--font-mono);
  font-size: 12px;
  font-style: normal;
  white-space: nowrap;
}

.candidate-brief {
  overflow: hidden;
  color: var(--muted);
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.panel-empty {
  padding: 26px 18px;
  color: var(--muted);
  font-size: 13px;
  text-align: center;
}

.search-error {
  margin-top: 14px;
  color: var(--rose);
  font-size: 13px;
}

.hot-words {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-top: 24px;
  color: var(--faint);
  font-size: 12px;
}

.hot-label {
  margin-right: 2px;
}

.hot-words button {
  padding: 6px 11px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--surface);
  color: var(--muted);
  font-family: var(--font-mono);
  font-size: 11px;
  cursor: pointer;
  transition: 140ms ease;
}

.hot-words button:hover {
  border-color: var(--green-line);
  background: var(--green-soft);
  color: var(--green);
}

.facts {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: clamp(24px, 5vw, 64px);
  width: min(820px, 100%);
  margin-top: clamp(48px, 10vh, 110px);
  padding-top: 22px;
  border-top: 1px solid var(--line);
}

.facts div {
  display: grid;
  gap: 3px;
  text-align: center;
}

.facts strong {
  color: var(--ink-soft);
  font-family: var(--font-reading);
  font-size: 18px;
  font-weight: 600;
}

.facts span {
  color: var(--faint);
  font-size: 11px;
}

@media (max-width: 720px) {
  .search-shell {
    padding-left: 14px;
  }

  .search-button {
    padding-inline: 18px;
  }

  .suggestion-row {
    grid-template-columns: 1fr;
    gap: 4px;
  }

  .candidate-brief {
    color: var(--faint);
  }

  .facts {
    margin-top: 56px;
  }
}
</style>
