<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import { ElMessageBox } from 'element-plus'
import type { ReadingNote, ReadingNoteType } from '@/types/api'

/**
 * 本篇阅读笔记：选中句子后由 AI 直接生成短语 / 固定搭配 / 语法点 / 易错点。
 * 展开后可看结构化解释，并可定位原文、重新生成解释、把短语加入生词本、
 * 把语法点加入语法闯关。状态与操作都属于父组件，这里只渲染与发事件。
 */
const props = defineProps<{
  notes: ReadingNote[]
  loading: boolean
  focusNoteId: number | null
  regeneratingId?: number | null
}>()

const emit = defineEmits<{
  jump: [note: ReadingNote]
  delete: [note: ReadingNote]
  regenerate: [note: ReadingNote]
  'add-vocab': [note: ReadingNote]
  'add-grammar': [note: ReadingNote]
}>()

const TYPE_LABEL: Record<ReadingNoteType, string> = {
  PHRASE: '短语',
  COLLOCATION: '固定搭配',
  SENTENCE: '句子解析',
  GRAMMAR: '语法点',
}

const expandedId = ref<number | null>(null)

watch(
  () => props.focusNoteId,
  (id) => {
    if (id == null) return
    expandedId.value = id
    nextTick(() => {
      document.getElementById(`reading-note-${id}`)?.scrollIntoView({ block: 'nearest' })
    })
  },
  { immediate: true },
)

function toggle(note: ReadingNote) {
  expandedId.value = expandedId.value === note.id ? null : note.id
}

function isVocabNote(note: ReadingNote) {
  return note.noteType === 'PHRASE' || note.noteType === 'COLLOCATION'
}

async function confirmDelete(note: ReadingNote) {
  try {
    await ElMessageBox.confirm(`删除这条「${TYPE_LABEL[note.noteType] ?? note.noteType}」笔记？`, '删除笔记', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning',
    })
    emit('delete', note)
  } catch {
    // 取消删除。
  }
}

function typeClass(note: ReadingNote) {
  return `note-type-${(note.noteType || '').toLowerCase()}`
}
</script>

<template>
  <section class="notes-panel" aria-label="阅读笔记">
    <div v-if="loading" class="notes-loading">
      <el-skeleton animated :rows="4" />
    </div>

    <div v-else-if="!notes.length" class="notes-empty">
      <strong>还没有笔记</strong>
      <p>选中一句想弄懂的句子，点工具栏的「记笔记」。AI 会直接拆出短语、固定搭配、语法点和易错点，并保存成笔记。</p>
    </div>

    <template v-else>
      <p class="notes-summary">共 {{ notes.length }} 条 · 点击条目查看 AI 生成的解析</p>
      <article
        v-for="note in notes"
        :id="`reading-note-${note.id}`"
        :key="note.id"
        class="note-card"
        :class="{ expanded: expandedId === note.id }"
      >
        <button type="button" class="note-head" @click="toggle(note)">
          <span class="note-type" :class="typeClass(note)">{{ TYPE_LABEL[note.noteType] ?? note.noteType }}</span>
          <span class="note-text">{{ note.selectedText }}</span>
          <span v-if="note.memo" class="note-memo-dot" title="有手写备注">·</span>
        </button>

        <div v-if="expandedId === note.id" class="note-body">
          <p v-if="note.memo" class="note-memo">{{ note.memo }}</p>

          <div v-if="note.aiJson" class="ai-detail">
            <div v-if="note.aiJson.translation" class="ai-block">
              <span class="ai-label">TRANSLATION</span>
              <p>{{ note.aiJson.translation }}</p>
            </div>
            <div v-if="note.aiJson.meaning" class="ai-block">
              <span class="ai-label">MEANING</span>
              <p>{{ note.aiJson.meaning }}</p>
            </div>
            <div v-if="note.aiJson.structure" class="ai-block">
              <span class="ai-label">STRUCTURE</span>
              <p>{{ note.aiJson.structure }}</p>
            </div>
            <div v-if="note.aiJson.grammar" class="ai-block">
              <span class="ai-label">GRAMMAR</span>
              <div class="part">
                <div class="part-head">
                  <strong>{{ note.aiJson.grammar.point }}</strong>
                  <span v-if="note.aiJson.grammar.cefrLevel" class="pill">
                    {{ note.aiJson.grammar.cefrLevel }}
                  </span>
                </div>
                <p>{{ note.aiJson.grammar.summary }}</p>
                <p v-if="note.aiJson.grammar.explanation" class="part-extra">
                  {{ note.aiJson.grammar.explanation }}
                </p>
              </div>
            </div>
            <div v-if="note.aiJson.grammarPoints?.length" class="ai-block">
              <span class="ai-label">GRAMMAR POINTS</span>
              <div v-for="(part, index) in note.aiJson.grammarPoints" :key="index" class="part">
                <div class="part-head">
                  <strong>{{ part.name }}</strong>
                  <span v-if="part.cefrLevel" class="pill">{{ part.cefrLevel }}</span>
                </div>
                <p v-if="part.explanation">{{ part.explanation }}</p>
                <p v-if="part.example" class="part-example">{{ part.example }}</p>
              </div>
            </div>
            <div v-if="note.aiJson.commonMistakes?.length" class="ai-block">
              <span class="ai-label">COMMON MISTAKES · 易错点</span>
              <div v-for="(mistake, index) in note.aiJson.commonMistakes" :key="index" class="part">
                <p v-if="mistake.wrong" class="mistake-line wrong">
                  <span class="mistake-mark">✗</span>
                  <span class="mistake-text">{{ mistake.wrong }}</span>
                </p>
                <p class="mistake-line right">
                  <span class="mistake-mark">✓</span>
                  <span class="mistake-text">{{ mistake.right }}</span>
                </p>
                <p v-if="mistake.explanation" class="mistake-why">{{ mistake.explanation }}</p>
              </div>
            </div>
            <div v-if="note.aiJson.collocations?.length" class="ai-block">
              <span class="ai-label">COLLOCATIONS</span>
              <div v-for="(part, index) in note.aiJson.collocations" :key="index" class="part">
                <div class="part-head">
                  <strong>{{ part.name }}</strong>
                  <span v-if="part.cefrLevel" class="pill">{{ part.cefrLevel }}</span>
                </div>
                <p v-if="part.explanation">{{ part.explanation }}</p>
                <p v-if="part.example" class="part-example">{{ part.example }}</p>
              </div>
            </div>
            <div v-if="note.aiJson.phrases?.length" class="ai-block">
              <span class="ai-label">PHRASES</span>
              <div v-for="(part, index) in note.aiJson.phrases" :key="index" class="part">
                <div class="part-head">
                  <strong>{{ part.name }}</strong>
                  <span v-if="part.cefrLevel" class="pill">{{ part.cefrLevel }}</span>
                </div>
                <p v-if="part.explanation">{{ part.explanation }}</p>
                <p v-if="part.example" class="part-example">{{ part.example }}</p>
              </div>
            </div>
            <p class="ai-meta">
              {{ note.provider === 'mock' ? 'Demo AI' : note.provider || 'AI' }}
              <template v-if="note.promptVersion"> · {{ note.promptVersion }}</template>
            </p>
          </div>

          <div v-else class="ai-empty">
            <span>还没有 AI 解释</span>
            <el-button
              size="small"
              :loading="regeneratingId === note.id"
              @click="emit('regenerate', note)"
            >
              生成 AI 解释
            </el-button>
          </div>

          <div class="note-actions">
            <el-button size="small" text @click="emit('jump', note)">定位原文</el-button>
            <el-button
              v-if="isVocabNote(note)"
              size="small"
              text
              @click="emit('add-vocab', note)"
            >
              加入生词本
            </el-button>
            <el-button
              v-if="note.noteType === 'GRAMMAR'"
              size="small"
              text
              :disabled="Boolean(note.grammarTopicId)"
              @click="emit('add-grammar', note)"
            >
              {{ note.grammarTopicId ? '已加入语法闯关' : '加入语法闯关' }}
            </el-button>
            <el-button
              v-if="note.aiJson"
              size="small"
              text
              :loading="regeneratingId === note.id"
              @click="emit('regenerate', note)"
            >
              重新生成
            </el-button>
            <el-button size="small" text type="danger" @click="confirmDelete(note)">删除</el-button>
          </div>
        </div>
      </article>
    </template>
  </section>
</template>

<style scoped>
.notes-loading {
  margin-top: 4px;
}

.notes-empty {
  display: grid;
  justify-items: center;
  gap: 6px;
  padding: 22px 12px;
  border: 1px dashed var(--line-strong);
  border-radius: 11px;
  text-align: center;
}

.notes-empty strong {
  font-size: 13px;
}

.notes-empty p {
  max-width: 240px;
  color: var(--faint);
  font-size: 12px;
  line-height: 1.65;
}

.notes-summary {
  margin-bottom: 10px;
  color: var(--faint);
  font-size: 11px;
}

.note-card {
  margin-bottom: 9px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface);
  overflow: hidden;
}

.note-card.expanded {
  border-color: var(--green-line);
}

.note-head {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  width: 100%;
  padding: 11px 12px;
  border: 0;
  background: transparent;
  text-align: left;
  cursor: pointer;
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

.note-type.note-type-phrase {
  background: var(--green-3);
  color: var(--green);
}

.note-type.note-type-collocation {
  background: var(--blue-soft);
  color: var(--blue);
}

.note-type.note-type-sentence {
  background: var(--amber-soft);
  color: var(--amber-text);
}

.note-type.note-type-grammar {
  background: var(--rose-soft);
  color: var(--rose);
}

.note-text {
  flex: 1;
  color: var(--ink);
  font-family: var(--font-reading);
  font-size: 14px;
  line-height: 1.5;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.note-memo-dot {
  color: var(--amber-text);
  font-size: 18px;
  line-height: 1;
}

.note-body {
  padding: 0 12px 11px;
}

.note-memo {
  margin-bottom: 10px;
  padding: 8px 10px;
  border-radius: 7px;
  background: var(--surface-2);
  color: var(--ink-soft);
  font-size: 12.5px;
  line-height: 1.6;
  white-space: pre-wrap;
}

.ai-block {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid var(--line);
}

.ai-label {
  color: var(--faint);
  font-size: 10px;
  font-weight: 800;
  letter-spacing: 0.12em;
}

.ai-block > p {
  margin-top: 4px;
  color: var(--muted);
  font-size: 12.5px;
  line-height: 1.65;
  white-space: pre-wrap;
}

.part {
  margin-top: 8px;
  padding: 8px 9px;
  border-radius: 8px;
  background: var(--surface-2);
}

.part-head {
  display: flex;
  align-items: center;
  gap: 6px;
}

.part-head strong {
  font-size: 12.5px;
}

.part p {
  margin-top: 3px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.6;
}

.part .part-example {
  color: var(--ink-soft);
  font-family: var(--font-reading);
  font-size: 13px;
}

.part .part-extra {
  color: var(--faint);
}

.part .mistake-line {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  font-family: var(--font-reading);
  font-size: 13px;
}

.part .mistake-line.wrong {
  color: var(--rose);
}

.part .mistake-line.wrong .mistake-text {
  text-decoration: line-through;
  text-decoration-thickness: 1px;
}

.part .mistake-line.right {
  color: var(--green);
}

.mistake-mark {
  flex: 0 0 auto;
  font-family: var(--font-mono);
  font-weight: 700;
}

.part .mistake-why {
  margin-top: 5px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.6;
}

.ai-meta {
  margin-top: 10px;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 10px;
}

.ai-empty {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 10px;
  padding: 9px 10px;
  border-radius: 8px;
  background: var(--surface-2);
  color: var(--faint);
  font-size: 12px;
}

.note-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 2px;
  margin-top: 10px;
}
</style>
