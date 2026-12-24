<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { ElMessage } from 'element-plus'
import {
  ArrowLeft,
  ArrowRight,
  Edit,
  List,
  Notebook,
  Reading,
  Tickets,
} from '@element-plus/icons-vue'
import { conceptApi, conceptNoteApi } from '@/api'
import ContentDrawer from '@/components/common/ContentDrawer.vue'
import ConceptNoteDialog from '@/components/concept/ConceptNoteDialog.vue'
import ConceptNoteSelectionBar from '@/components/concept/ConceptNoteSelectionBar.vue'
import ConceptNotesPanel from '@/components/concept/ConceptNotesPanel.vue'
import ReadingToc from '@/components/reading/ReadingToc.vue'
import { adjacentKnowledgeNodes } from '@/utils/conceptTree'
import { extractToc, renderMarkdown } from '@/utils/markdown'
import { errorMessage } from '@/utils/error'
import { BLOCK_SELECTOR, findTextRange, normalizeForMatch, wrapTextMatches } from '@/utils/textMatch'
import type {
  ConceptNote,
  ConceptNoteType,
  ConceptNodeDetail,
  ConceptTree,
  ConceptTreeNode,
} from '@/types/api'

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

// 上下知识点按左侧知识树的深度优先顺序切换，只跳过目录/根节点。
const tree = ref<ConceptTree | null>(null)
let treeRequest: Promise<void> | null = null

function ensureTree() {
  if (tree.value || treeRequest) return treeRequest
  treeRequest = conceptApi
    .tree()
    .then((data) => {
      tree.value = data
    })
    .catch(() => {
      // 知识树加载失败只影响上下知识点导航，不影响当前讲义阅读。
    })
    .finally(() => {
      treeRequest = null
    })
  return treeRequest
}

const adjacent = computed(() => {
  if (!tree.value || nodeId.value == null) return { previous: null, next: null }
  return adjacentKnowledgeNodes(tree.value.root, nodeId.value)
})
const previousNode = computed(() => adjacent.value.previous)
const nextNode = computed(() => adjacent.value.next)
const previousTitle = computed(() =>
  previousNode.value ? `上一个知识点：${previousNode.value.name}` : '已经是第一个知识点',
)
const nextTitle = computed(() =>
  nextNode.value ? `下一个知识点：${nextNode.value.name}` : '已经是最后一个知识点',
)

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

// ---- 讲义笔记：私人批注 + 整节笔记，左侧抽屉；目录仍在右侧 ----
const proseEl = ref<HTMLElement | null>(null)
const notes = ref<ConceptNote[]>([])
const notesLoading = ref(false)
const notesError = ref('')
const notesOpen = ref(false)
const noteDialogOpen = ref(false)
const noteSaving = ref(false)
const editingNote = ref<ConceptNote | null>(null)
const focusNoteId = ref<number | null>(null)
const missingNoteIds = ref<number[]>([])

const draftQuote = ref('')
const draftContext = ref('')
const draftHeadingId = ref<string | null>(null)
const draftHeadingText = ref<string | null>(null)
const draftBlockIndex = ref<number | null>(null)
const draftType = ref<ConceptNoteType>('SUPPLEMENT')
const draftContent = ref('')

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

function openKnowledgeNode(node: ConceptTreeNode | null) {
  if (!node) return
  router.push({ name: 'concept-study', params: { id: node.id } })
}

/* ---- 讲义笔记：列表 / 高亮 / 定位 / 编辑 ---- */

function resetDraft() {
  draftQuote.value = ''
  draftContext.value = ''
  draftHeadingId.value = null
  draftHeadingText.value = null
  draftBlockIndex.value = null
  draftType.value = 'SUPPLEMENT'
  draftContent.value = ''
}

function resetNotes() {
  notes.value = []
  notesLoading.value = false
  notesError.value = ''
  notesOpen.value = false
  noteDialogOpen.value = false
  noteSaving.value = false
  editingNote.value = null
  focusNoteId.value = null
  missingNoteIds.value = []
  resetDraft()
}

async function loadNotes() {
  const id = nodeId.value
  if (id == null || !isKnowledge.value) {
    notes.value = []
    notesError.value = ''
    missingNoteIds.value = []
    return
  }
  notesLoading.value = true
  notesError.value = ''
  try {
    const list = await conceptNoteApi.list(id)
    if (nodeId.value !== id) return
    notes.value = list
    await nextTick()
    refreshNoteMarks()
  } catch (err) {
    if (nodeId.value !== id) return
    notes.value = []
    missingNoteIds.value = []
    notesError.value = errorMessage(err, '加载笔记失败')
  } finally {
    if (nodeId.value === id) notesLoading.value = false
  }
}

function createNoteMark(note: ConceptNote): HTMLElement {
  const mark = document.createElement('span')
  mark.className = `concept-note-mark note-type-${(note.noteType || '').toLowerCase()}`
  mark.dataset.noteId = String(note.id)
  return mark
}

/** 先全剥再重包，保证任意次刷新都收敛到同一 DOM。 */
function stripNoteMarks() {
  const root = proseEl.value
  if (!root) return
  root.querySelectorAll('span.concept-note-mark').forEach((mark) => {
    const parent = mark.parentNode
    if (!parent) return
    parent.replaceChild(document.createTextNode(mark.textContent ?? ''), mark)
    parent.normalize()
  })
}

function refreshNoteMarks() {
  const root = proseEl.value
  if (!root) return
  stripNoteMarks()
  if (!isKnowledge.value || !notes.value.length) {
    missingNoteIds.value = []
    return
  }

  const blocks = Array.from(root.querySelectorAll<HTMLElement>(BLOCK_SELECTOR))
  const entries = notes.value
    .filter((note) => Boolean(note.selectedText?.trim()))
    .sort((a, b) => (b.selectedText?.length ?? 0) - (a.selectedText?.length ?? 0))
  const skip = (node: Text) =>
    Boolean(node.parentElement?.closest('pre, code, script, style, span.concept-note-mark'))
  const missing: number[] = []

  for (const note of entries) {
    const quote = note.selectedText ?? ''
    const scoped = note.blockIndex != null ? blocks[note.blockIndex] : null
    let wrapped = 0
    if (scoped) {
      wrapped = wrapTextMatches(scoped, quote, () => createNoteMark(note), skip)
    }
    if (!wrapped) {
      wrapped = wrapTextMatches(root, quote, () => createNoteMark(note), skip)
    }
    // A note covered by a longer mark is still present in the text, so it is not
    // reported as missing; it just does not get its own underline.
    if (!wrapped && !findTextRange(root, quote)) {
      missing.push(note.id)
    }
  }
  missingNoteIds.value = missing
}

function toggleNotes() {
  notesOpen.value = !notesOpen.value
}

function focusNote(id: number) {
  focusNoteId.value = id
  notesOpen.value = true
}

/** 点正文高亮 → 左侧抽屉聚焦；链接保持可点。 */
function onProseClick(event: MouseEvent) {
  const target = event.target as HTMLElement | null
  const mark = target?.closest('span.concept-note-mark') as HTMLElement | null
  if (!mark) return
  if (target?.closest('a')) return
  const id = Number(mark.dataset.noteId)
  if (!Number.isFinite(id)) return
  focusNote(id)
}

function openCreateFromSelection(payload: {
  selectedText: string
  contextText: string
  headingId: string | null
  headingText: string | null
  blockIndex: number | null
}) {
  editingNote.value = null
  draftQuote.value = payload.selectedText
  draftContext.value = payload.contextText
  draftHeadingId.value = payload.headingId
  draftHeadingText.value = payload.headingText
  draftBlockIndex.value = payload.blockIndex
  draftType.value = 'SUPPLEMENT'
  draftContent.value = ''
  noteDialogOpen.value = true
}

function openNodeNote() {
  editingNote.value = null
  resetDraft()
  noteDialogOpen.value = true
}

function openEditNote(note: ConceptNote) {
  editingNote.value = note
  draftQuote.value = note.selectedText ?? ''
  draftContext.value = note.contextText ?? ''
  draftHeadingId.value = note.headingId ?? null
  draftHeadingText.value = note.headingText ?? null
  draftBlockIndex.value = note.blockIndex ?? null
  draftType.value = note.noteType
  draftContent.value = note.content
  noteDialogOpen.value = true
}

async function saveNote(payload: { noteType: ConceptNoteType; content: string }) {
  const id = nodeId.value
  if (id == null || noteSaving.value) return
  const editing = editingNote.value
  noteSaving.value = true
  try {
    let saved: ConceptNote
    if (editing) {
      saved = await conceptNoteApi.update(editing.id, payload)
    } else {
      saved = await conceptNoteApi.create(id, {
        noteType: payload.noteType,
        selectedText: draftQuote.value || undefined,
        contextText: draftContext.value || undefined,
        headingId: draftHeadingId.value || undefined,
        headingText: draftHeadingText.value || undefined,
        blockIndex: draftBlockIndex.value,
        content: payload.content,
      })
    }
    noteDialogOpen.value = false
    editingNote.value = null
    await loadNotes()
    notesOpen.value = true
    focusNoteId.value = saved.id
    ElMessage.success(editing ? '笔记已更新' : '笔记已保存')
  } catch (err) {
    ElMessage.error(errorMessage(err, editing ? '更新笔记失败' : '保存笔记失败'))
  } finally {
    noteSaving.value = false
  }
}

async function removeNote(note: ConceptNote) {
  try {
    await conceptNoteApi.remove(note.id)
    if (focusNoteId.value === note.id) focusNoteId.value = null
    await loadNotes()
    ElMessage.success('笔记已删除')
  } catch (err) {
    ElMessage.error(errorMessage(err, '删除笔记失败'))
  }
}

function jumpToNote(note: ConceptNote) {
  const root = proseEl.value
  const quote = note.selectedText?.trim()
  if (!root || !quote) return

  const blocks = Array.from(root.querySelectorAll<HTMLElement>(BLOCK_SELECTOR))
  const scoped = note.blockIndex != null ? blocks[note.blockIndex] : null
  const range = (scoped ? findTextRange(scoped, quote) : null) ?? findTextRange(root, quote)
  if (range) {
    range.startContainer.parentElement?.scrollIntoView({ behavior: 'smooth', block: 'center' })
    return
  }
  if (note.headingId) {
    const heading = document.getElementById(note.headingId)
    if (heading) {
      heading.scrollIntoView({ behavior: 'smooth', block: 'start' })
      return
    }
  }
  if (note.headingText) {
    const heading = Array.from(
      root.querySelectorAll<HTMLElement>('h1, h2, h3, h4, h5, h6'),
    ).find((element) => normalizeForMatch(element.textContent ?? '') === note.headingText)
    if (heading) {
      heading.scrollIntoView({ behavior: 'smooth', block: 'start' })
      return
    }
  }
  ElMessage.info('原文位置已变化，无法定位')
}

async function load() {
  if (nodeId.value == null) {
    error.value = '节点不存在'
    loading.value = false
    return
  }
  loading.value = true
  error.value = ''
  detail.value = null
  resetNotes()
  void ensureTree()
  try {
    detail.value = await conceptApi.node(nodeId.value)
  } catch (err) {
    error.value = errorMessage(err, '加载讲义失败')
    detail.value = null
  } finally {
    loading.value = false
  }
  if (detail.value && isKnowledge.value && nodeId.value != null) {
    await nextTick()
    refreshNoteMarks()
    void loadNotes()
    // 记录本次学习/回顾：后端同一天只记一次，按艾宾浩斯曲线推进下次回顾时间。
    void conceptApi.study(nodeId.value).catch(() => {
      // 学习记录失败不影响讲义阅读，下次打开会再次尝试。
    })
  }
}

watch(nodeId, load, { immediate: true })
watch(notes, () => nextTick(refreshNoteMarks), { deep: true })
watch(html, () => nextTick(refreshNoteMarks))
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
            <el-button
              size="small"
              :disabled="!previousNode"
              :title="previousTitle"
              @click="openKnowledgeNode(previousNode)"
            >
              <el-icon><ArrowLeft /></el-icon>
              上一个知识点
            </el-button>
            <el-button size="small" @click="goPractice">
              <el-icon><Tickets /></el-icon>
              要点练习
            </el-button>
            <el-button size="small" @click="goEdit">
              <el-icon><Edit /></el-icon>
              编辑讲义
            </el-button>
            <el-button
              size="small"
              :disabled="!nextNode"
              :title="nextTitle"
              @click="openKnowledgeNode(nextNode)"
            >
              下一个知识点
              <el-icon><ArrowRight /></el-icon>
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
        <div
          ref="proseEl"
          class="prose study-prose"
          @click="onProseClick"
          v-html="html"
        />
      </article>

      <ConceptNoteSelectionBar :root="proseEl" @pick="openCreateFromSelection" />

      <!-- 外层页面动画期间会改变 fixed 的包含块，左右入口都需要 Teleport 到 body。 -->
      <Teleport to="body">
        <div class="side-tabs side-tabs-left">
          <button
            type="button"
            class="side-tab"
            :class="{ active: notesOpen }"
            title="本讲义的私人笔记"
            @click="toggleNotes"
          >
            <el-icon><Notebook /></el-icon>
            <span>笔记</span>
            <span v-if="notes.length" class="tab-count">{{ notes.length }}</span>
          </button>
        </div>
        <div v-if="!tocOpen" class="side-tabs side-tabs-right">
          <button type="button" class="side-tab" title="展开讲义目录" @click="tocOpen = true">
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

      <ContentDrawer
        v-model="notesOpen"
        class="study-note-drawer"
        title="讲义笔记"
        eyebrow="LECTURE NOTES"
        direction="ltr"
        size="min(360px, 90vw)"
        offset="var(--sidebar-width)"
      >
        <template #header-extra>
          <span class="drawer-badge">{{ notes.length }} 条</span>
        </template>
        <ConceptNotesPanel
          :notes="notes"
          :loading="notesLoading"
          :error="notesError"
          :focus-note-id="focusNoteId"
          :missing-note-ids="missingNoteIds"
          @retry="loadNotes"
          @create="openNodeNote"
          @jump="jumpToNote"
          @edit="openEditNote"
          @delete="removeNote"
        />
      </ContentDrawer>

      <ConceptNoteDialog
        v-model="noteDialogOpen"
        :mode="editingNote ? 'edit' : 'create'"
        :quote="draftQuote"
        :context="draftContext"
        :default-type="draftType"
        :content="draftContent"
        :saving="noteSaving"
        @save="saveNote"
      />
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
  flex-wrap: wrap;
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

/* 左右侧签：笔记贴侧边栏右缘，目录贴视口右缘，各自打开自己的抽屉。 */
.side-tabs {
  position: fixed;
  top: 50%;
  z-index: 80;
  display: flex;
  flex-direction: column;
  gap: 10px;
  transform: translateY(-50%);
}

.side-tabs-left {
  left: var(--sidebar-width);
}

.side-tabs-right {
  right: 0;
}

/* 左抽屉锚定在侧边栏右缘：动画期间裁掉侧边栏区域，让它从菜单边缘滑出。 */
:global(.is-drawer.el-modal-drawer:has(> .study-note-drawer)) {
  clip-path: inset(0 0 0 var(--sidebar-width));
}

.side-tab {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 14px 10px;
  border: 1px solid var(--line);
  background: var(--surface);
  box-shadow: var(--shadow-sm);
  color: var(--muted);
  font-size: 12px;
  cursor: pointer;
  transition: color 0.15s ease, border-color 0.15s ease;
}

.side-tabs-left .side-tab {
  border-left: 0;
  border-radius: 0 10px 10px 0;
}

.side-tabs-right .side-tab {
  border-right: 0;
  border-radius: 10px 0 0 10px;
}

.side-tab:hover,
.side-tab.active {
  border-color: var(--green-2);
  color: var(--green);
}

.tab-count {
  position: absolute;
  top: -7px;
  left: -7px;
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

.side-tabs-left .tab-count {
  right: -7px;
  left: auto;
}

.drawer-badge {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 10px;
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

/* 讲义笔记高亮：补充=绿、纠错=玫红、疑问=琥珀虚线。 */
.study-prose :deep(span.concept-note-mark) {
  padding-bottom: 2px;
  border-bottom: 3px solid var(--green-2);
  border-radius: 2px 2px 0 0;
  background: var(--green-3);
  cursor: pointer;
  transition: background-color 0.15s ease;
}

.study-prose :deep(span.concept-note-mark:hover) {
  background: var(--green-line);
}

.study-prose :deep(span.concept-note-mark.note-type-correction) {
  border-bottom-color: var(--rose);
  background: var(--rose-soft);
}

.study-prose :deep(span.concept-note-mark.note-type-correction:hover) {
  background: var(--rose-line);
}

.study-prose :deep(span.concept-note-mark.note-type-question) {
  border-bottom-style: dashed;
  border-bottom-color: var(--amber);
  background: var(--amber-soft);
}

.study-prose :deep(span.concept-note-mark.note-type-question:hover) {
  background: var(--amber-line);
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
