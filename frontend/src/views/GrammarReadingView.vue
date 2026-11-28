<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, ArrowUp, List, ZoomIn, ZoomOut } from '@element-plus/icons-vue'
import { grammarApi } from '@/api'
import { errorMessage } from '@/utils/error'
import { extractToc, renderMarkdown, type TocItem } from '@/utils/markdown'
import type { GrammarLesson } from '@/types/api'
import ReadingToc from '@/components/reading/ReadingToc.vue'
import ContentDrawer from '@/components/common/ContentDrawer.vue'

const BASE_FONT = 17
const FONT_SCALE_KEY = 'grammar.fontScale'
const MIN_SCALE = 0.85
const MAX_SCALE = 1.3

const route = useRoute()
const router = useRouter()

const lesson = ref<GrammarLesson | null>(null)
const loading = ref(true)
const error = ref('')
const tocOpen = ref(false)
const activeId = ref('')
const showBackTop = ref(false)
const fontScale = ref(loadFontScale())

const slug = computed(() => String(route.params.slug ?? ''))
const contentMd = computed(() => lesson.value?.contentMd ?? '')
const lessonHtml = computed(() => renderMarkdown(contentMd.value))
const examples = computed(() => lesson.value?.examples ?? [])
const mastered = computed(() => lesson.value?.topic.status === 'MASTERED')

/** 目录 = 讲义里的 markdown 小节 + 文末的例句附录。 */
const toc = computed<TocItem[]>(() => {
  const items = extractToc(contentMd.value)
  if (examples.value.length) {
    items.push({ id: 'lesson-examples', text: '技术场景例句', level: 2 })
  }
  return items
})

function loadFontScale(): number {
  const raw = localStorage.getItem(FONT_SCALE_KEY)
  if (raw === null) return 1
  const stored = Number(raw)
  if (!Number.isFinite(stored)) return 1
  return Math.min(MAX_SCALE, Math.max(MIN_SCALE, Number(stored.toFixed(1))))
}

function increaseFont() {
  fontScale.value = Math.min(MAX_SCALE, Number((fontScale.value + 0.1).toFixed(1)))
}

function decreaseFont() {
  fontScale.value = Math.max(MIN_SCALE, Number((fontScale.value - 0.1).toFixed(1)))
}

watch(fontScale, (value) => localStorage.setItem(FONT_SCALE_KEY, String(value)))

async function load(slugValue: string) {
  loading.value = true
  error.value = ''
  try {
    lesson.value = await grammarApi.lesson(slugValue)
    activeId.value = toc.value[0]?.id ?? ''
    await nextTick()
    updateActiveHeading()
  } catch (err) {
    error.value = errorMessage(err, '加载讲义失败')
    lesson.value = null
  } finally {
    loading.value = false
  }
}

watch(slug, (value) => {
  if (value) load(value)
}, { immediate: true })

function topbarOffset(): number {
  const raw = Number.parseFloat(
    getComputedStyle(document.documentElement).getPropertyValue('--topbar-height'),
  )
  return Number.isFinite(raw) ? raw : 80
}

/** 目录高亮：最后一个已经越过顶部安全线的标题就是当前小节。 */
function updateActiveHeading() {
  const items = toc.value
  if (!items.length) return
  if (window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 4) {
    activeId.value = items[items.length - 1].id
    return
  }
  const threshold = topbarOffset() + 24
  let current = items[0].id
  for (const item of items) {
    const element = document.getElementById(item.id)
    if (!element) continue
    if (element.getBoundingClientRect().top <= threshold) current = item.id
    else break
  }
  activeId.value = current
}

let scrollFrame = 0
function onScroll() {
  if (scrollFrame) return
  scrollFrame = requestAnimationFrame(() => {
    scrollFrame = 0
    showBackTop.value = window.scrollY > 480
    updateActiveHeading()
  })
}

function onResize() {
  updateActiveHeading()
}

function scrollTo(id: string) {
  document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  if (tocOpen.value) tocOpen.value = false
}

function backToTop() {
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

function goHub() {
  router.push(`/grammar/${slug.value}`)
}

function goPractice() {
  router.push(`/grammar/${slug.value}/practice`)
}

function goWrong() {
  router.push(`/grammar/${slug.value}/wrong`)
}

onMounted(() => {
  window.addEventListener('scroll', onScroll, { passive: true })
  window.addEventListener('resize', onResize)
})

onUnmounted(() => {
  window.removeEventListener('scroll', onScroll)
  window.removeEventListener('resize', onResize)
  if (scrollFrame) cancelAnimationFrame(scrollFrame)
})
</script>

<template>
  <div class="page doc-page">
    <button type="button" class="back-link" @click="goHub">
      <el-icon><ArrowLeft /></el-icon> 返回节点
    </button>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="12" />
    </div>
    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <el-button @click="router.push('/grammar')">回到语法地图</el-button>
    </div>

    <template v-else-if="lesson">
      <header class="doc-head">
        <div class="doc-head-main">
          <div class="doc-tags">
            <span class="pill green">{{ lesson.topic.cefrLevel }}</span>
            <span class="pill">{{ mastered ? '已掌握' : '学习节点' }}</span>
            <span class="pill">掌握度 {{ Math.round(lesson.topic.mastery) }}%</span>
          </div>
          <h1>{{ lesson.topic.title }}</h1>
          <p class="doc-summary">{{ lesson.topic.summary }}</p>
        </div>
        <div class="doc-controls">
          <el-button class="toc-trigger" plain @click="tocOpen = true">
            <el-icon><List /></el-icon>
            目录
          </el-button>
          <div class="font-controls">
            <el-button circle size="small" title="缩小字体" @click="decreaseFont">
              <el-icon><ZoomOut /></el-icon>
            </el-button>
            <span class="font-label">{{ Math.round(fontScale * 100) }}%</span>
            <el-button circle size="small" title="放大字体" @click="increaseFont">
              <el-icon><ZoomIn /></el-icon>
            </el-button>
          </div>
        </div>
      </header>

      <div class="doc-shell">
        <aside class="doc-toc">
          <p class="toc-eyebrow">ON THIS PAGE</p>
          <ReadingToc
            :items="toc"
            :active-id="activeId"
            empty-text="这个讲义没有分节标题。"
            aria-label="讲义目录"
            @select="scrollTo"
          />
        </aside>

        <article class="card doc-card">
          <div class="lesson-doc" :style="{ fontSize: `${BASE_FONT * fontScale}px` }">
            <div class="prose" v-html="lessonHtml" />

            <section v-if="examples.length" class="example-appendix">
              <h2 id="lesson-examples">技术场景例句</h2>
              <div class="example-list">
                <div v-for="(example, index) in examples" :key="index" class="example">
                  <span class="example-index">{{ String(index + 1).padStart(2, '0') }}</span>
                  <p class="example-en">{{ example.sentence }}</p>
                  <p class="example-zh">{{ example.translation }}</p>
                  <p class="example-note">{{ example.note }}</p>
                </div>
              </div>
            </section>
          </div>

          <div class="doc-end">
            <span>END OF LESSON</span>
            <div class="doc-end-actions">
              <el-button @click="goHub">返回节点</el-button>
              <el-button v-if="lesson.history.recentWrong.length" plain @click="goWrong">
                最近错题
              </el-button>
              <el-button type="primary" @click="goPractice">
                进入闯关 <span class="end-count">3 张试卷</span>
              </el-button>
            </div>
          </div>
        </article>
      </div>

      <ContentDrawer
        v-model="tocOpen"
        title="讲义目录"
        eyebrow="ON THIS PAGE"
        direction="rtl"
        size="min(300px, 86vw)"
      >
        <ReadingToc
          :items="toc"
          :active-id="activeId"
          empty-text="这个讲义没有分节标题。"
          aria-label="讲义目录"
          @select="scrollTo"
        />
      </ContentDrawer>

      <Teleport to="body">
        <button
          v-show="showBackTop"
          type="button"
          class="back-top"
          title="回到顶部"
          @click="backToTop"
        >
          <el-icon><ArrowUp /></el-icon>
          <span>顶部</span>
        </button>
      </Teleport>
    </template>
  </div>
</template>

<style scoped>
.back-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-bottom: 20px;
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

.doc-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 28px;
  margin-bottom: 26px;
}

.doc-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
}

.doc-head h1 {
  margin-top: 12px;
  font-family: var(--font-reading);
  font-size: clamp(32px, 3.6vw, 46px);
  font-weight: 500;
  letter-spacing: -0.04em;
  line-height: 1.08;
}

.doc-summary {
  max-width: 720px;
  margin-top: 10px;
  color: var(--muted);
  font-size: 14px;
  line-height: 1.65;
}

.doc-controls {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.toc-trigger {
  display: none;
}

.font-controls {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 8px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--surface);
}

.font-label {
  min-width: 38px;
  color: var(--muted);
  font-family: var(--font-mono);
  font-size: 11px;
  text-align: center;
}

.doc-shell {
  display: grid;
  grid-template-columns: 184px minmax(0, 1fr);
  gap: 24px;
  align-items: start;
}

.doc-toc {
  position: sticky;
  top: calc(var(--topbar-height, 80px) + 24px);
  max-height: calc(100vh - var(--topbar-height, 80px) - 48px);
  overflow-y: auto;
  padding: 2px 2px 12px 0;
}

.toc-eyebrow {
  margin-bottom: 10px;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
  letter-spacing: 0.18em;
}

.doc-card {
  padding: clamp(24px, 3.4vw, 52px);
}

.lesson-doc {
  max-width: 800px;
  margin: 0 auto;
}

.lesson-doc :deep(.prose) {
  line-height: 1.9;
}

.lesson-doc :deep(.prose h2),
.lesson-doc :deep(.prose h3),
.lesson-doc :deep(.prose h4),
.lesson-doc :deep(.prose h5) {
  scroll-margin-top: calc(var(--topbar-height, 80px) + 20px);
}

.lesson-doc :deep(.prose h2) {
  margin: 1.7em 0 0.6em;
  font-size: 1.42em;
  line-height: 1.25;
}

.lesson-doc :deep(.prose h3) {
  margin: 1.4em 0 0.5em;
  font-size: 1.16em;
}

.lesson-doc :deep(.prose h2:first-child) {
  margin-top: 0;
}

.lesson-doc :deep(.prose p) {
  margin-bottom: 1.1em;
}

.lesson-doc :deep(.prose p:last-child) {
  margin-bottom: 0;
}

.example-appendix {
  margin-top: 2.6em;
  padding-top: 1.6em;
  border-top: 1px solid var(--line);
}

.example-appendix h2 {
  margin: 0 0 1.1em;
  font-family: var(--font-reading);
  font-size: 1.42em;
  font-weight: 600;
  line-height: 1.25;
  scroll-margin-top: calc(var(--topbar-height, 80px) + 20px);
}

.example-list {
  display: grid;
  gap: 1.1em;
}

.example {
  padding-top: 0.9em;
  border-top: 1px solid var(--line);
}

.example:first-child {
  padding-top: 0;
  border-top: 0;
}

.example-index {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 0.55em;
  letter-spacing: 0.08em;
}

.example-en {
  margin-top: 0.2em;
  color: var(--ink);
  font-family: var(--font-reading);
  font-size: 1.05em;
  line-height: 1.45;
}

.example-zh {
  margin-top: 0.3em;
  color: var(--muted);
  font-size: 0.72em;
}

.example-note {
  margin-top: 0.3em;
  color: var(--faint);
  font-size: 0.66em;
  line-height: 1.6;
}

.doc-end {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  max-width: 800px;
  margin: 52px auto 0;
  padding-top: 20px;
  border-top: 1px solid var(--line);
}

.doc-end > span {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.15em;
}

.doc-end-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
}

.end-count {
  margin-left: 6px;
  opacity: 0.75;
  font-size: 11px;
  font-weight: 400;
}

.back-top {
  position: fixed;
  right: 28px;
  bottom: 32px;
  z-index: 90;
  display: flex;
  align-items: center;
  gap: 5px;
  padding: 10px 14px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--surface);
  box-shadow: var(--shadow-md);
  color: var(--muted);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  transition:
    color 0.15s ease,
    border-color 0.15s ease;
}

.back-top:hover {
  border-color: var(--green-line);
  color: var(--green);
}

@media (max-width: 1000px) {
  .doc-shell {
    grid-template-columns: minmax(0, 1fr);
  }

  .doc-toc {
    display: none;
  }

  .toc-trigger {
    display: inline-flex;
  }
}

@media (max-width: 760px) {
  .doc-head {
    flex-direction: column;
    align-items: flex-start;
    gap: 16px;
  }

  .doc-controls {
    width: 100%;
    justify-content: space-between;
  }

  .doc-card {
    padding: 22px 18px 28px;
  }

  .doc-end {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
