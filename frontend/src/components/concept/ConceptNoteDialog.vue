<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { ConceptNoteType } from '@/types/api'

/**
 * 保存/编辑一条讲义笔记。选中原文只读展示；类型只影响标签和高亮颜色，
 * 内容纯文本保存，不做 Markdown 或 AI 解释。
 */
const props = withDefaults(
  defineProps<{
    modelValue: boolean
    mode: 'create' | 'edit'
    /** 选中的原文；整节笔记为空。 */
    quote?: string
    context?: string
    defaultType?: ConceptNoteType
    content?: string
    saving?: boolean
  }>(),
  {
    quote: '',
    context: '',
    defaultType: 'SUPPLEMENT',
    content: '',
    saving: false,
  },
)

const emit = defineEmits<{
  'update:modelValue': [open: boolean]
  save: [payload: { noteType: ConceptNoteType; content: string }]
}>()

const TYPE_OPTIONS: { value: ConceptNoteType; label: string; hint: string }[] = [
  { value: 'SUPPLEMENT', label: '补充', hint: '讲义没讲到的用法、例外或对比例子' },
  { value: 'CORRECTION', label: '纠错', hint: '讲义有误、过时或表述不准' },
  { value: 'QUESTION', label: '疑问', hint: '没看懂，先记下来待查证' },
]

const noteType = ref<ConceptNoteType>(props.defaultType)
const text = ref('')

watch(
  () => props.modelValue,
  (open) => {
    if (!open) return
    noteType.value = props.defaultType
    text.value = props.content
  },
)

const visible = computed({
  get: () => props.modelValue,
  set: (open: boolean) => emit('update:modelValue', open),
})

const title = computed(() => {
  if (props.mode === 'edit') return '编辑讲义笔记'
  return props.quote.trim() ? '记一条讲义笔记' : '写一条整节笔记'
})

function submit() {
  const content = text.value.trim()
  if (!content || props.saving) return
  emit('save', { noteType: noteType.value, content })
}
</script>

<template>
  <el-dialog v-model="visible" width="min(470px, 92vw)" :close-on-click-modal="false">
    <template #header>
      <strong class="save-title">{{ title }}</strong>
    </template>

    <div v-if="quote" class="save-section">
      <span class="save-label">选中的原文</span>
      <blockquote class="save-quote">{{ quote }}</blockquote>
      <p v-if="context && context !== quote" class="save-context">{{ context }}</p>
    </div>
    <div v-else class="node-hint">
      这条笔记会挂在当前知识点上，不绑定具体段落；选中讲义里的一段话可以记更精确的批注。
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
      <span class="save-label">笔记内容</span>
      <el-input
        v-model="text"
        type="textarea"
        :rows="4"
        maxlength="2000"
        show-word-limit
        placeholder="写点自己的理解、补充的例子，或待查证的问题…"
      />
    </div>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="!text.trim()" @click="submit">
        保存笔记
      </el-button>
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
  max-height: 160px;
  margin: 0;
  padding: 10px 12px;
  overflow: auto;
  border-left: 3px solid var(--green-2);
  border-radius: 0 8px 8px 0;
  background: var(--surface-2);
  color: var(--ink);
  font-family: var(--font-reading);
  font-size: 15px;
  line-height: 1.55;
  white-space: pre-wrap;
}

.save-context {
  display: -webkit-box;
  margin-top: 6px;
  overflow: hidden;
  color: var(--faint);
  font-size: 11.5px;
  line-height: 1.55;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.node-hint {
  padding: 10px 12px;
  border: 1px dashed var(--line-strong);
  border-radius: 9px;
  background: var(--surface-2);
  color: var(--muted);
  font-size: 12px;
  line-height: 1.65;
}

.type-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.type-card {
  display: grid;
  gap: 2px;
  padding: 9px 10px;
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
  line-height: 1.4;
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

@media (max-width: 560px) {
  .type-grid {
    grid-template-columns: 1fr;
  }
}
</style>
