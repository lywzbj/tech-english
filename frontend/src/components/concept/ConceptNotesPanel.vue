<script setup lang="ts">
import { computed, nextTick, watch } from 'vue'
import { ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import type { ConceptNote, ConceptNoteType } from '@/types/api'

/**
 * 当前知识点的私人笔记列表。整节笔记排在前面，其余按正文块顺序排列；
 * 状态与操作都在父组件，这里只渲染和发事件。
 */
const props = defineProps<{
  notes: ConceptNote[]
  loading: boolean
  error: string
  focusNoteId: number | null
  missingNoteIds: number[]
}>()

const emit = defineEmits<{
  retry: []
  create: []
  jump: [note: ConceptNote]
  edit: [note: ConceptNote]
  delete: [note: ConceptNote]
}>()

const TYPE_LABEL: Record<ConceptNoteType, string> = {
  SUPPLEMENT: '补充',
  CORRECTION: '纠错',
  QUESTION: '疑问',
}

const orderedNotes = computed(() =>
  [...props.notes].sort((a, b) => {
    const left = a.blockIndex ?? -1
    const right = b.blockIndex ?? -1
    return left - right || a.id - b.id
  }),
)

const missingSet = computed(() => new Set(props.missingNoteIds))

watch(
  () => props.focusNoteId,
  (id) => {
    if (id == null) return
    nextTick(() => {
      document.getElementById(`concept-note-${id}`)?.scrollIntoView({ block: 'nearest' })
    })
  },
  { immediate: true },
)

function typeLabel(note: ConceptNote): string {
  return TYPE_LABEL[note.noteType] ?? note.noteType
}

function typeClass(note: ConceptNote): string {
  return `note-type-${(note.noteType || '').toLowerCase()}`
}

async function confirmDelete(note: ConceptNote) {
  try {
    await ElMessageBox.confirm(`删除这条「${typeLabel(note)}」笔记？`, '删除笔记', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning',
    })
    emit('delete', note)
  } catch {
    // 取消删除。
  }
}
</script>

<template>
  <section class="notes-panel" aria-label="讲义笔记">
    <el-button class="create-note" type="primary" plain @click="emit('create')">
      <el-icon><Plus /></el-icon>
      写整节笔记
    </el-button>

    <div v-if="loading" class="notes-loading">
      <el-skeleton animated :rows="4" />
    </div>

    <div v-else-if="error" class="notes-state">
      <strong>笔记加载失败</strong>
      <p>{{ error }}</p>
      <el-button size="small" @click="emit('retry')">重试</el-button>
    </div>

    <div v-else-if="!notes.length" class="notes-state notes-empty">
      <strong>还没有笔记</strong>
      <p>选中讲义里的一段话，点「记笔记」；也可以直接写整节笔记。笔记只有你自己能看到。</p>
    </div>

    <template v-else>
      <p class="notes-summary">共 {{ notes.length }} 条 · 仅自己可见</p>
      <article
        v-for="note in orderedNotes"
        :id="`concept-note-${note.id}`"
        :key="note.id"
        class="note-card"
        :class="{ focused: focusNoteId === note.id }"
      >
        <header class="note-head">
          <span class="note-type" :class="typeClass(note)">{{ typeLabel(note) }}</span>
          <span v-if="note.selectedText" class="note-quote" :title="note.selectedText">{{ note.selectedText }}</span>
          <span v-else class="note-node-label">整节笔记</span>
          <span
            v-if="note.selectedText && missingSet.has(note.id)"
            class="note-missing"
            title="讲义正文已改动，暂时找不到这段原文"
          >
            原文已变化
          </span>
        </header>

        <p class="note-content">{{ note.content }}</p>

        <footer class="note-actions">
          <el-button
            v-if="note.selectedText"
            size="small"
            text
            @click="emit('jump', note)"
          >
            定位原文
          </el-button>
          <el-button size="small" text @click="emit('edit', note)">编辑</el-button>
          <el-button size="small" text type="danger" @click="confirmDelete(note)">删除</el-button>
        </footer>
      </article>
    </template>
  </section>
</template>

<style scoped>
.create-note {
  width: 100%;
  margin-bottom: 12px;
}

.notes-loading {
  margin-top: 4px;
}

.notes-state {
  display: grid;
  justify-items: center;
  gap: 6px;
  padding: 22px 12px;
  border: 1px dashed var(--line-strong);
  border-radius: 11px;
  text-align: center;
}

.notes-state strong {
  font-size: 13px;
}

.notes-state p {
  max-width: 260px;
  color: var(--faint);
  font-size: 12px;
  line-height: 1.65;
}

.notes-empty strong {
  color: var(--muted);
}

.notes-summary {
  margin-bottom: 10px;
  color: var(--faint);
  font-size: 11px;
}

.note-card {
  margin-bottom: 9px;
  padding: 11px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface);
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.note-card.focused {
  border-color: var(--green-2);
  box-shadow: 0 0 0 2px var(--green-3);
}

.note-head {
  display: flex;
  align-items: flex-start;
  gap: 7px;
}

.note-type {
  flex: 0 0 auto;
  padding: 2px 7px;
  border-radius: 5px;
  background: var(--surface-3);
  color: var(--muted);
  font-size: 10px;
  font-weight: 700;
  white-space: nowrap;
}

.note-type.note-type-supplement {
  background: var(--green-3);
  color: var(--green);
}

.note-type.note-type-correction {
  background: var(--rose-soft);
  color: var(--rose);
}

.note-type.note-type-question {
  background: var(--amber-soft);
  color: var(--amber-text);
}

.note-quote {
  min-width: 0;
  flex: 1;
  overflow: hidden;
  display: -webkit-box;
  color: var(--ink-soft);
  font-family: var(--font-reading);
  font-size: 13px;
  line-height: 1.5;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.note-node-label {
  flex: 1;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.5;
}

.note-missing {
  flex: 0 0 auto;
  padding: 2px 6px;
  border-radius: 5px;
  background: var(--amber-soft);
  color: var(--amber-text);
  font-size: 10px;
  white-space: nowrap;
}

.note-content {
  margin-top: 8px;
  color: var(--ink-soft);
  font-size: 12.5px;
  line-height: 1.65;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}

.note-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 2px;
  margin-top: 8px;
  padding-top: 7px;
  border-top: 1px solid var(--line);
}
</style>
