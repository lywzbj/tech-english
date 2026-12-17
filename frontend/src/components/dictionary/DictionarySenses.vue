<script setup lang="ts">
import { computed } from 'vue'
import type { DictionarySense } from '@/types/api'

/**
 * 单词义项列表：把「n. 苹果；苹果树」这类文本拆成词性徽标 + 释义正文。
 * 单词详情页和复习卡片共用，保证两处释义展示一致。
 */
const props = withDefaults(
  defineProps<{
    senses?: DictionarySense[]
  }>(),
  {
    senses: () => [],
  },
)

const POS_PATTERN = /^([a-zA-Z]+\.(?:\s*[&/,]\s*[a-zA-Z]+\.)*)\s+(.+)$/

const rows = computed(() =>
  (props.senses ?? []).map((sense) => {
    const text = sense.text ?? ''
    const match = POS_PATTERN.exec(text.trim())
    return {
      index: sense.index,
      pos: match ? match[1] : '',
      body: match ? match[2] : text,
    }
  }),
)
</script>

<template>
  <ol v-if="rows.length" class="sense-list">
    <li
      v-for="(sense, rowIndex) in rows"
      :key="`${sense.index}-${rowIndex}`"
      class="sense-item"
    >
      <span class="sense-index">{{ sense.index + 1 }}</span>
      <div class="sense-body">
        <span v-if="sense.pos" class="sense-pos">{{ sense.pos }}</span>
        <p>{{ sense.body }}</p>
      </div>
    </li>
  </ol>
</template>

<style scoped>
.sense-list {
  display: grid;
  gap: 0;
  margin: 0;
  padding: 0;
  list-style: none;
}

.sense-item {
  display: flex;
  gap: 14px;
  padding: 14px 2px;
  border-bottom: 1px solid var(--line);
}

.sense-item:last-child {
  border-bottom: 0;
  padding-bottom: 4px;
}

.sense-index {
  display: grid;
  place-items: center;
  flex: 0 0 auto;
  width: 24px;
  height: 24px;
  margin-top: 2px;
  border-radius: 8px;
  background: var(--surface-3);
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 10px;
}

.sense-body {
  min-width: 0;
}

.sense-pos {
  display: inline-block;
  margin-bottom: 5px;
  padding: 2px 7px;
  border-radius: 5px;
  background: var(--green-soft);
  color: var(--green);
  font-family: var(--font-mono);
  font-size: 10px;
  font-weight: 700;
}

.sense-body p {
  color: var(--ink-soft);
  font-size: 15px;
  line-height: 1.75;
  overflow-wrap: anywhere;
}
</style>
