<script setup lang="ts">
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'

const props = withDefaults(
  defineProps<{
    source?: string | null
    emptyText?: string
  }>(),
  {
    source: '',
    emptyText: '',
  },
)

const html = computed(() => renderMarkdown(props.source ?? ''))
</script>

<template>
  <div v-if="source" class="prose markdown-content" v-html="html" />
  <p v-else-if="emptyText" class="markdown-empty">{{ emptyText }}</p>
</template>

<style scoped>
.markdown-content {
  font-size: 14px;
  line-height: 1.85;
  overflow-wrap: anywhere;
}

.markdown-empty {
  margin: 0;
  color: var(--muted);
  font-size: 12px;
}
</style>
