<script setup lang="ts">
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'

const props = withDefaults(
  defineProps<{
    modelValue: string
    placeholder?: string
    maxlength?: number
    /** Stretch to the parent's height; the parent must define a height. */
    fill?: boolean
  }>(),
  {
    placeholder: '用 Markdown 写讲义，支持标题、列表、代码块、引用……',
    maxlength: 20_000,
    fill: false,
  },
)

const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

const previewHtml = computed(() => renderMarkdown(props.modelValue))
</script>

<template>
  <div class="markdown-editor" :class="{ fill }">
    <section class="editor-pane">
      <header class="pane-head">
        <span>编辑</span>
        <span class="pane-count">{{ modelValue.length }} / {{ maxlength }}</span>
      </header>
      <textarea
        class="editor-input"
        :value="modelValue"
        :maxlength="maxlength"
        :placeholder="placeholder"
        spellcheck="false"
        @input="emit('update:modelValue', ($event.target as HTMLTextAreaElement).value)"
      />
    </section>

    <section class="preview-pane">
      <header class="pane-head">
        <span>实时预览</span>
      </header>
      <div v-if="modelValue.trim()" class="preview-body prose" v-html="previewHtml" />
      <p v-else class="preview-empty">左侧输入 Markdown 后，这里会实时显示讲义效果。</p>
    </section>
  </div>
</template>

<style scoped>
.markdown-editor {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 12px;
  min-height: 380px;
}

.markdown-editor.fill {
  height: 100%;
  min-height: 0;
}

.markdown-editor.fill .editor-input,
.markdown-editor.fill .preview-body {
  min-height: 0;
}

.editor-pane,
.preview-pane {
  display: flex;
  flex-direction: column;
  min-width: 0;
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--surface);
}

.pane-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 8px 12px;
  border-bottom: 1px solid var(--line);
  background: var(--surface-2);
  color: var(--muted);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.08em;
}

.pane-count {
  color: var(--faint);
  font-family: var(--font-mono);
  font-weight: 400;
  letter-spacing: 0;
}

.editor-input {
  flex: 1;
  width: 100%;
  min-height: 330px;
  padding: 14px 16px;
  border: 0;
  outline: none;
  resize: none;
  background: transparent;
  color: var(--ink);
  font-family: var(--font-mono);
  font-size: 13px;
  line-height: 1.7;
}

.editor-input::placeholder {
  color: var(--faint);
}

.preview-body {
  flex: 1;
  min-height: 330px;
  padding: 14px 18px;
  overflow: auto;
}

.preview-empty {
  flex: 1;
  margin: 0;
  padding: 18px;
  color: var(--muted);
  font-size: 12px;
}

@media (max-width: 900px) {
  .markdown-editor {
    grid-template-columns: 1fr;
  }

  .editor-input,
  .preview-body {
    min-height: 220px;
  }
}
</style>
