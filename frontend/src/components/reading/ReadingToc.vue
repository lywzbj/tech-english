<script setup lang="ts">
import type { TocItem } from '@/utils/markdown'

withDefaults(
  defineProps<{
    items: TocItem[]
    /** 当前阅读位置对应的小节 id；不传时目录不显示高亮。 */
    activeId?: string
    emptyText?: string
    ariaLabel?: string
  }>(),
  {
    activeId: '',
    emptyText: '这篇文章没有分节标题。',
    ariaLabel: '文章目录',
  },
)

const emit = defineEmits<{
  (e: 'select', id: string): void
}>()
</script>

<template>
  <nav v-if="items.length" class="toc-list" :aria-label="ariaLabel">
    <button
      v-for="item in items"
      :key="item.id"
      type="button"
      class="toc-item"
      :class="{
        sub: item.level === 3,
        deep: item.level >= 4,
        active: item.id === activeId,
      }"
      :aria-current="item.id === activeId ? 'true' : undefined"
      @click="emit('select', item.id)"
    >
      {{ item.text }}
    </button>
  </nav>
  <p v-else class="toc-empty">{{ emptyText }}</p>
</template>

<style scoped>
.toc-list {
  display: grid;
  gap: 1px;
}

.toc-item {
  padding: 7px 9px;
  border: 0;
  border-left: 2px solid transparent;
  border-radius: 0 5px 5px 0;
  background: transparent;
  color: var(--muted);
  font-size: 13px;
  line-height: 1.55;
  cursor: pointer;
  text-align: left;
}

.toc-item:hover {
  border-left-color: var(--green-2);
  background: var(--surface-2);
  color: var(--ink);
}

.toc-item.active {
  border-left-color: var(--green);
  background: var(--surface-2);
  color: var(--ink);
  font-weight: 600;
}

.toc-item.sub {
  padding-left: 22px;
  font-size: 12px;
}

.toc-item.deep {
  padding-left: 34px;
  font-size: 12px;
  color: var(--muted);
}

.toc-empty {
  color: var(--faint);
  font-size: 12px;
}
</style>
