<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { ArrowLeft, Edit, List, Reading, Tickets } from '@element-plus/icons-vue'
import { conceptApi } from '@/api'
import ContentDrawer from '@/components/common/ContentDrawer.vue'
import ReadingToc from '@/components/reading/ReadingToc.vue'
import { extractToc, renderMarkdown } from '@/utils/markdown'
import { errorMessage } from '@/utils/error'
import type { ConceptNodeDetail } from '@/types/api'

const route = useRoute()
const router = useRouter()

const detail = ref<ConceptNodeDetail | null>(null)
const loading = ref(true)
const error = ref('')

const nodeId = computed(() => {
  const raw = route.params.id
  const value = Array.isArray(raw) ? raw[0] : raw
  const id = Number(value)
  return Number.isFinite(id) ? id : null
})

const isKnowledge = computed(() => detail.value?.nodeType === 'KNOWLEDGE')
const html = computed(() => renderMarkdown(detail.value?.contentMd ?? ''))
const toc = computed(() => extractToc(detail.value?.contentMd ?? ''))
const updatedLabel = computed(() =>
  detail.value?.updatedAt ? dayjs(detail.value.updatedAt).format('YYYY-MM-DD HH:mm') : '',
)

// 讲义目录做成右侧折叠抽屉：展开时悬浮在正文右侧，不挤压阅读区宽度。
const TOC_OPEN_KEY = 'concept.tocOpen'
const tocOpen = ref(localStorage.getItem(TOC_OPEN_KEY) === '1')
watch(tocOpen, (open) => localStorage.setItem(TOC_OPEN_KEY, open ? '1' : '0'))

function scrollTo(id: string) {
  document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

function goBack() {
  if (detail.value) {
    router.push({ name: 'concepts', query: { nodeId: detail.value.id } })
  } else {
    router.push({ name: 'concepts' })
  }
}

function goPractice() {
  if (detail.value) {
    router.push({ name: 'concept-practice', params: { id: detail.value.id } })
  }
}

function goEdit() {
  if (detail.value) {
    router.push({ name: 'concept-edit', params: { id: detail.value.id } })
  }
}

async function load() {
  if (nodeId.value == null) {
    error.value = '节点不存在'
    loading.value = false
    return
  }
  loading.value = true
  error.value = ''
  try {
    detail.value = await conceptApi.node(nodeId.value)
  } catch (err) {
    error.value = errorMessage(err, '加载讲义失败')
    detail.value = null
  } finally {
    loading.value = false
  }
}

watch(nodeId, load, { immediate: true })
</script>

<template>
  <div class="page study-page">
    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="12" />
    </div>

    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <el-button @click="goBack">返回概念知识</el-button>
    </div>

    <div v-else-if="detail && !isKnowledge" class="empty lecture-empty">
      <span class="empty-icon"><el-icon><Reading /></el-icon></span>
      <strong>目录节点没有讲义</strong>
      <p>请选择一个知识节点开始学习。</p>
      <el-button @click="goBack">返回概念知识</el-button>
    </div>

    <template v-else-if="detail">
      <header class="study-head">
        <div class="study-column study-topbar">
          <button type="button" class="back-link" @click="goBack">
            <el-icon><ArrowLeft /></el-icon>
            返回概念知识
          </button>
          <div class="study-topbar-actions">
            <el-button size="small" @click="goPractice">
              <el-icon><Tickets /></el-icon>
              习题练习
            </el-button>
            <el-button size="small" @click="goEdit">
              <el-icon><Edit /></el-icon>
              编辑讲义
            </el-button>
          </div>
        </div>

        <div class="study-column study-intro">
          <p class="eyebrow">CONCEPT LECTURE</p>
          <h1 class="study-title">{{ detail.name }}</h1>
          <p class="study-meta">
            <span v-if="updatedLabel">更新于 {{ updatedLabel }}</span>
            <span v-if="updatedLabel" class="meta-dot">·</span>
            <span>{{ Math.max(detail.contentMd?.length ?? 0, 0) }} 字符</span>
          </p>
        </div>
      </header>

      <article class="card study-article">
        <div class="prose study-prose" v-html="html" />
      </article>

      <!-- 外层页面动画期间会改变 fixed 的包含块，目录入口需要 Teleport 到 body。 -->
      <Teleport to="body">
        <div v-if="!tocOpen" class="side-tabs">
          <button
            type="button"
            class="side-tab"
            title="展开讲义目录"
            @click="tocOpen = true"
          >
            <el-icon><List /></el-icon>
            <span>目录</span>
          </button>
        </div>
      </Teleport>

      <ContentDrawer
        v-model="tocOpen"
        title="讲义目录"
        eyebrow="ON THIS PAGE"
        direction="rtl"
        size="min(300px, 86vw)"
      >
        <ReadingToc :items="toc" @select="scrollTo" />
      </ContentDrawer>
    </template>
  </div>
</template>

<style scoped>
.study-page {
  max-width: 1040px;
  margin: 0 auto;
}

.study-head {
  margin-bottom: 26px;
}

/*
 * 阅读列与卡片正文同宽：884 = 52 内边距 + 780 正文，
 * 与 .study-article 的 52px 内边距 + 780px 正文列对齐。
 */
.study-column {
  max-width: 884px;
  margin-inline: auto;
  padding-inline: 52px;
}

.study-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 26px;
}

.study-topbar-actions {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 8px;
}

.back-link {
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

.back-link:hover {
  color: var(--green);
}

.study-head .eyebrow {
  margin-bottom: 10px;
}

.study-title {
  max-width: 860px;
  overflow-wrap: anywhere;
  font-family: var(--font-reading);
  font-size: clamp(34px, 4.4vw, 54px);
  font-weight: 600;
  letter-spacing: -0.045em;
  line-height: 1.08;
}

.study-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 16px;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 10px;
}

.meta-dot {
  color: var(--line);
}

/* 右侧目录入口：与阅读页一致，抽屉关闭时贴在视口右缘。 */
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

.side-tab:hover {
  border-color: var(--green-2);
  color: var(--green);
}

.study-article {
  padding: 42px 52px 56px;
}

.study-prose {
  max-width: 780px;
  margin: 0 auto;
  font-size: 16px;
  line-height: 1.9;
}

.study-prose :deep(h1) {
  font-size: 34px;
}

.study-prose :deep(h2) {
  margin-top: 36px;
  font-size: 26px;
}

.study-prose :deep(h3) {
  font-size: 20px;
}

.study-prose :deep(p) {
  line-height: 1.9;
}

/* 目录跳转时给 sticky 顶栏留出空间，标题不会被遮住。 */
.study-prose :deep(h1),
.study-prose :deep(h2),
.study-prose :deep(h3),
.study-prose :deep(h4),
.study-prose :deep(h5) {
  scroll-margin-top: 100px;
}

.lecture-empty {
  padding: 48px 24px;
}

.lecture-empty .empty-icon {
  color: var(--green-2);
  font-size: 24px;
}

.lecture-empty p {
  color: var(--muted);
  font-size: 13px;
}

@media (max-width: 900px) {
  .study-column {
    padding-inline: 20px;
  }

  .study-topbar {
    align-items: flex-start;
    flex-direction: column;
    gap: 10px;
    margin-bottom: 18px;
  }

  .study-article {
    padding: 24px 20px 32px;
  }

  .study-prose {
    font-size: 15px;
  }

  .side-tab {
    padding: 12px 8px;
    font-size: 11px;
  }
}
</style>
