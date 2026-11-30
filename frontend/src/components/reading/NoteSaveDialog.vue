<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { ReadingNoteType } from '@/types/api'

/**
 * 保存阅读笔记：选中原文只读展示，用户选类型（短语/固定搭配/句子/语法点）
 * 并可写备注。保存时后端自动生成结构化 AI 解释（句子含结构/语法/搭配/短语）。
 */
const props = defineProps<{
  modelValue: boolean
  text: string
  context: string
  defaultType: ReadingNoteType
  saving: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [open: boolean]
  save: [payload: { noteType: ReadingNoteType; memo: string }]
}>()

const TYPE_OPTIONS: { value: ReadingNoteType; label: string; hint: string }[] = [
  { value: 'PHRASE', label: '短语', hint: '几个词组成的表达' },
  { value: 'COLLOCATION', label: '固定搭配', hint: '习惯性共现的组合' },
  { value: 'SENTENCE', label: '句子', hint: '结构 / 语法 / 搭配 / 短语' },
  { value: 'GRAMMAR', label: '语法点', hint: '可加入语法闯关' },
]

const noteType = ref<ReadingNoteType>(props.defaultType)
const memo = ref('')

watch(
  () => props.modelValue,
  (open) => {
    if (!open) return
    noteType.value = props.defaultType
    memo.value = ''
  },
)

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

function submit() {
  if (!props.text.trim() || props.saving) return
  emit('save', { noteType: noteType.value, memo: memo.value.trim() })
}
</script>

<template>
  <el-dialog v-model="visible" width="min(470px, 92vw)" :close-on-click-modal="false">
    <template #header>
      <strong class="save-title">记一条阅读笔记</strong>
    </template>

    <div class="save-section">
      <span class="save-label">选中的原文</span>
      <blockquote class="save-quote">{{ text }}</blockquote>
      <p v-if="context && context !== text" class="save-context">{{ context }}</p>
    </div>

    <div class="save-section">
      <span class="save-label">类型</span>
      <div class="type-grid">
        <button
          v-for="option in TYPE_OPTIONS"
          :key="option.value"
          type="button"
          class="type-card"
          :class="{ active: noteType === option.value }"
          @click="noteType = option.value"
        >
          <strong>{{ option.label }}</strong>
          <span>{{ option.hint }}</span>
        </button>
      </div>
    </div>

    <div class="save-section">
      <span class="save-label">备注（可选）</span>
      <el-input
        v-model="memo"
        type="textarea"
        :rows="3"
        maxlength="1000"
        show-word-limit
        placeholder="写点自己的理解或当时的想法，复习时会一起看到"
      />
    </div>

    <p class="save-hint">
      保存后会自动生成 AI 解释：句子会拆出句子结构、语法点、固定搭配和短语，并随笔记一起保存。
    </p>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存笔记</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.save-title {
  font-size: 16px;
}

.save-section {
  margin-top: 14px;
}

.save-section:first-child {
  margin-top: 0;
}

.save-label {
  display: block;
  margin-bottom: 6px;
  color: var(--faint);
  font-size: 10px;
  font-weight: 800;
  letter-spacing: 0.12em;
  text-transform: uppercase;
}

.save-quote {
  margin: 0;
  padding: 10px 12px;
  border-left: 3px solid var(--green-2);
  border-radius: 0 8px 8px 0;
  background: var(--surface-2);
  color: var(--ink);
  font-family: var(--font-reading);
  font-size: 15px;
  line-height: 1.55;
  max-height: 160px;
  overflow: auto;
  white-space: pre-wrap;
}

.save-context {
  margin-top: 6px;
  color: var(--faint);
  font-size: 11.5px;
  line-height: 1.55;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.type-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.type-card {
  display: grid;
  gap: 2px;
  padding: 9px 11px;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: var(--surface);
  text-align: left;
  cursor: pointer;
  transition: border-color 0.15s ease, background 0.15s ease;
}

.type-card strong {
  color: var(--ink);
  font-size: 13px;
}

.type-card span {
  color: var(--faint);
  font-size: 11px;
}

.type-card:hover {
  border-color: var(--green-line);
}

.type-card.active {
  border-color: var(--green-2);
  background: var(--green-3);
}

.type-card.active strong {
  color: var(--green);
}

.save-hint {
  margin-top: 14px;
  color: var(--faint);
  font-size: 11.5px;
  line-height: 1.6;
}
</style>
