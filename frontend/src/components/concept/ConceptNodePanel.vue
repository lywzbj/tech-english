<script setup lang="ts">
import { computed } from 'vue'
import dayjs from 'dayjs'
import { Document, Folder, FolderOpened, Reading } from '@element-plus/icons-vue'
import { findConceptNode } from '@/utils/conceptTree'
import type { ConceptNodeDetail, ConceptNodeType, ConceptTreeNode } from '@/types/api'

const props = defineProps<{
  node: ConceptTreeNode | null
  detail: ConceptNodeDetail | null
  root: ConceptTreeNode
  detailLoading: boolean
}>()

const emit = defineEmits<{
  study: [node: ConceptTreeNode]
}>()

const nodeType = computed<ConceptNodeType>(
  () => props.detail?.nodeType ?? props.node?.nodeType ?? 'DIRECTORY',
)

const isKnowledge = computed(() => nodeType.value === 'KNOWLEDGE')

const summary = computed(() => props.detail?.summary?.trim() ?? '')

const parentLabel = computed(() => {
  const parent = props.detail?.parentId ?? props.node?.parentId
  if (parent == null) return '—'
  return findConceptNode(props.root, parent)?.name ?? '—'
})

const updatedLabel = computed(() =>
  props.detail?.updatedAt ? dayjs(props.detail.updatedAt).format('YYYY-MM-DD HH:mm') : '',
)

const typeLabel = computed(() => {
  if (nodeType.value === 'ROOT') return 'ROOT'
  if (nodeType.value === 'DIRECTORY') return 'DIRECTORY'
  return 'KNOWLEDGE'
})

const nodeIcon = computed(() => {
  if (nodeType.value === 'ROOT') return FolderOpened
  if (nodeType.value === 'DIRECTORY') return Folder
  return Document
})

const directoryHint = computed(() =>
  nodeType.value === 'ROOT'
    ? '这是全局共享的概念知识树根节点。选一个知识节点开始学习，或使用节点上的按钮新增目录和知识节点。'
    : '这是一个目录节点，用于组织概念。选一个知识节点开始学习。',
)
</script>

<template>
  <section class="node-panel card">
    <template v-if="node">
      <header class="panel-head">
        <div class="view-title-row">
          <span class="view-icon" :class="nodeType.toLowerCase()">
            <el-icon><component :is="nodeIcon" /></el-icon>
          </span>
          <div class="view-title-copy">
            <p class="eyebrow">{{ typeLabel }}</p>
            <h2 class="panel-title">{{ node.name }}</h2>
            <p class="panel-sub">
              <span>上级：{{ parentLabel }}</span>
              <span v-if="node.depth"> · 第 {{ node.depth }} 层</span>
              <span v-if="updatedLabel"> · 更新于 {{ updatedLabel }}</span>
            </p>
          </div>
        </div>
      </header>

      <div class="panel-scroll">
        <div v-if="detailLoading" class="panel-loading">
          <el-skeleton animated :rows="5" />
        </div>

        <template v-else-if="isKnowledge">
          <div class="summary-block">
            <p class="summary-label">摘要</p>
            <p v-if="summary" class="summary-text">{{ summary }}</p>
            <p v-else class="summary-empty">
              该知识节点还没有摘要。点击左侧节点上的编辑按钮补充概要信息。
            </p>
          </div>

          <div class="study-cta">
            <el-button type="primary" size="large" @click="emit('study', node)">
              <el-icon><Reading /></el-icon>
              开始学习
            </el-button>
            <p>进入独立讲义页，阅读完整 Markdown 内容。</p>
          </div>
        </template>

        <div v-else class="directory-overview">
          <p class="overview-lead">{{ directoryHint }}</p>
          <p class="overview-meta">{{ node.children.length }} 个子节点</p>
        </div>
      </div>
    </template>

    <div v-else class="panel-empty">
      <div class="empty">
        <span class="empty-icon">?</span>
        <strong>从左侧选择一个节点</strong>
      </div>
    </div>
  </section>
</template>

<style scoped>
.node-panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.panel-head {
  flex: 0 0 auto;
  padding: 24px 26px;
  border-bottom: 1px solid var(--line);
}

.panel-head .eyebrow {
  margin-bottom: 4px;
}

.panel-title {
  overflow-wrap: anywhere;
  font-family: var(--font-reading);
  font-size: clamp(26px, 3vw, 36px);
  font-weight: 600;
  letter-spacing: -0.03em;
  line-height: 1.15;
}

.panel-sub {
  margin-top: 8px;
  color: var(--muted);
  font-size: 11px;
}

.view-title-row {
  display: flex;
  align-items: flex-start;
  gap: 16px;
  min-width: 0;
}

.view-icon {
  display: grid;
  place-items: center;
  flex: 0 0 auto;
  width: 48px;
  height: 48px;
  border-radius: 14px;
  background: var(--surface-2);
  color: var(--muted);
  font-size: 22px;
}

.view-icon.root {
  background: var(--green-soft);
  color: var(--green);
}

.view-icon.knowledge {
  background: var(--green-soft);
  color: var(--green-2);
}

.view-title-copy {
  min-width: 0;
}

.panel-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 30px 26px 38px;
}

.panel-loading {
  padding: 8px 0;
}

.summary-block {
  max-width: 720px;
  padding: 20px 22px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface-2);
}

.summary-label {
  margin-bottom: 8px;
  color: var(--green-2);
  font-size: 10px;
  font-weight: 800;
  letter-spacing: 0.16em;
}

.summary-text {
  color: var(--ink-soft);
  font-size: 15px;
  line-height: 1.85;
  white-space: pre-wrap;
}

.summary-empty {
  color: var(--muted);
  font-size: 13px;
  line-height: 1.8;
}

.study-cta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  margin-top: 28px;
}

.study-cta p {
  color: var(--faint);
  font-size: 11px;
}

.directory-overview {
  padding: 4px 0 2px;
}

.overview-lead {
  max-width: 640px;
  color: var(--muted);
  font-size: 14px;
  line-height: 1.8;
}

.overview-meta {
  margin-top: 10px;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 11px;
}

.panel-empty {
  display: grid;
  flex: 1;
  place-items: center;
  padding: 24px;
}

@media (max-width: 1000px) {
  .panel-head {
    padding: 20px;
  }

  .panel-scroll {
    padding: 22px 20px 30px;
  }
}
</style>
