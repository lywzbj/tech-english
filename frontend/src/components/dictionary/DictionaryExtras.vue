<script setup lang="ts">
import { computed, reactive, watch } from 'vue'
import { ArrowRight } from '@element-plus/icons-vue'
import type { DictionaryPhrase, DictionarySynonym, DictionaryWordForm } from '@/types/api'

type ExtrasSection = 'examTypes' | 'forms' | 'phrases' | 'synonyms'

/**
 * 词典扩展信息：考试范围、词形变化、常用短语、同义词。
 * 在线词条有这些字段，离线条目为空数组；所有位置统一用本组件，无内容时隐藏。
 * 复习卡片通过 collapsible 让各区块默认收起，点击标题展开查看。
 */
const props = withDefaults(
  defineProps<{
    examTypes?: string[]
    wordForms?: DictionaryWordForm[]
    phrases?: DictionaryPhrase[]
    synonyms?: DictionarySynonym[]
    /** 短语最多展示条数；0 表示全部 */
    maxPhrases?: number
    /** 同义词组最多展示组数；0 表示全部 */
    maxSynonyms?: number
    /** 是否把各扩展区块折叠为可展开标题 */
    collapsible?: boolean
  }>(),
  {
    examTypes: () => [],
    wordForms: () => [],
    phrases: () => [],
    synonyms: () => [],
    maxPhrases: 0,
    maxSynonyms: 0,
    collapsible: false,
  },
)

const openSections = reactive<Record<ExtrasSection, boolean>>({
  examTypes: false,
  forms: false,
  phrases: false,
  synonyms: false,
})

function toggleSection(section: ExtrasSection) {
  openSections[section] = !openSections[section]
}

watch(
  () => [props.examTypes, props.wordForms, props.phrases, props.synonyms],
  () => {
    openSections.examTypes = false
    openSections.forms = false
    openSections.phrases = false
    openSections.synonyms = false
  },
)

const exams = computed(() => props.examTypes ?? [])
const forms = computed(() => props.wordForms ?? [])
const allPhrases = computed(() => props.phrases ?? [])
const shownPhrases = computed(() =>
  props.maxPhrases > 0 ? allPhrases.value.slice(0, props.maxPhrases) : allPhrases.value,
)
const hiddenPhraseCount = computed(() => allPhrases.value.length - shownPhrases.value.length)
const allSynonyms = computed(() => props.synonyms ?? [])
const shownSynonyms = computed(() =>
  props.maxSynonyms > 0 ? allSynonyms.value.slice(0, props.maxSynonyms) : allSynonyms.value,
)
const hiddenSynonymCount = computed(() => allSynonyms.value.length - shownSynonyms.value.length)

const hasContent = computed(
  () =>
    exams.value.length > 0 ||
    forms.value.length > 0 ||
    shownPhrases.value.length > 0 ||
    shownSynonyms.value.length > 0,
)
</script>

<template>
  <div v-if="hasContent" class="dict-extras" :class="{ 'is-collapsible': collapsible }">
    <section v-if="exams.length" class="extras-block">
      <button
        v-if="collapsible"
        type="button"
        class="extras-toggle"
        :aria-expanded="openSections.examTypes"
        @click="toggleSection('examTypes')"
      >
        <span class="extras-title">考试范围</span>
        <span class="extras-toggle-meta">
          {{ exams.length }} 项
          <el-icon><ArrowRight /></el-icon>
        </span>
      </button>
      <div v-if="!collapsible || openSections.examTypes" class="extras-exams">
        <span v-if="!collapsible" class="extras-label">考试范围</span>
        <span v-for="exam in exams" :key="exam" class="extras-pill">{{ exam }}</span>
      </div>
    </section>

    <section v-if="forms.length" class="extras-block">
      <button
        v-if="collapsible"
        type="button"
        class="extras-toggle"
        :aria-expanded="openSections.forms"
        @click="toggleSection('forms')"
      >
        <span class="extras-title">词形变化</span>
        <span class="extras-toggle-meta">
          {{ forms.length }} 项
          <el-icon><ArrowRight /></el-icon>
        </span>
      </button>
      <h4 v-else class="extras-title">词形变化</h4>
      <dl v-if="!collapsible || openSections.forms" class="extras-forms">
        <div v-for="(form, index) in forms" :key="`${form.name}-${index}`">
          <dt>{{ form.name }}</dt>
          <dd>{{ form.value }}</dd>
        </div>
      </dl>
    </section>

    <section v-if="shownPhrases.length" class="extras-block">
      <button
        v-if="collapsible"
        type="button"
        class="extras-toggle"
        :aria-expanded="openSections.phrases"
        @click="toggleSection('phrases')"
      >
        <span class="extras-title">常用短语</span>
        <span class="extras-toggle-meta">
          {{ allPhrases.length }} 条
          <el-icon><ArrowRight /></el-icon>
        </span>
      </button>
      <h4 v-else class="extras-title">
        常用短语<span v-if="hiddenPhraseCount"> · 共 {{ allPhrases.length }} 条</span>
      </h4>
      <template v-if="!collapsible || openSections.phrases">
        <ul class="extras-phrases">
          <li v-for="(item, index) in shownPhrases" :key="`${item.phrase}-${index}`">
            <strong>{{ item.phrase }}</strong>
            <p>{{ item.translations.join('；') }}</p>
          </li>
        </ul>
        <p v-if="hiddenPhraseCount" class="extras-more">
          还有 {{ hiddenPhraseCount }} 条短语，可在词典详情页查看全部。
        </p>
      </template>
    </section>

    <section v-if="shownSynonyms.length" class="extras-block">
      <button
        v-if="collapsible"
        type="button"
        class="extras-toggle"
        :aria-expanded="openSections.synonyms"
        @click="toggleSection('synonyms')"
      >
        <span class="extras-title">同义词</span>
        <span class="extras-toggle-meta">
          {{ allSynonyms.length }} 组
          <el-icon><ArrowRight /></el-icon>
        </span>
      </button>
      <h4 v-else class="extras-title">
        同义词<span v-if="hiddenSynonymCount"> · 共 {{ allSynonyms.length }} 组</span>
      </h4>
      <template v-if="!collapsible || openSections.synonyms">
        <div class="extras-synonyms">
          <div v-for="(group, index) in shownSynonyms" :key="`${group.pos}-${index}`">
            <div class="extras-synonym-words">
              <span v-if="group.pos" class="extras-pos">{{ group.pos }}</span>
              <span v-for="item in group.words" :key="item" class="extras-chip">
                {{ item }}
              </span>
            </div>
            <p v-if="group.translation" class="extras-translation">{{ group.translation }}</p>
          </div>
        </div>
        <p v-if="hiddenSynonymCount" class="extras-more">
          还有 {{ hiddenSynonymCount }} 组同义词，可在词典详情页查看全部。
        </p>
      </template>
    </section>
  </div>
</template>

<style scoped>
.dict-extras {
  display: grid;
  gap: 12px;
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px dashed var(--line);
}

.extras-exams {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.extras-label {
  color: var(--faint);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.08em;
}

.extras-pill {
  padding: 2px 8px;
  border: 1px solid var(--green-line);
  border-radius: 999px;
  background: var(--green-soft);
  color: var(--green);
  font-size: 10px;
}

.extras-block {
  display: grid;
  gap: 7px;
}

.extras-title {
  margin: 0;
  color: var(--muted);
  font-size: 10px;
  font-weight: 800;
  letter-spacing: 0.1em;
}

.extras-toggle {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--muted);
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.extras-toggle:hover .extras-title,
.extras-toggle:hover .extras-toggle-meta {
  color: var(--green);
}

.extras-toggle-meta {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--faint);
  font-size: 10px;
  white-space: nowrap;
}

.extras-toggle .el-icon {
  font-size: 10px;
  transition: transform 150ms ease;
}

.extras-toggle[aria-expanded='true'] .el-icon {
  transform: rotate(90deg);
}

.dict-extras.is-collapsible {
  gap: 8px;
}

.is-collapsible .extras-block {
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
}

.extras-forms {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(130px, 1fr));
  gap: 6px;
  margin: 0;
}

.extras-forms div {
  padding: 6px 9px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--surface-2);
}

.extras-forms dt {
  color: var(--faint);
  font-size: 10px;
}

.extras-forms dd {
  margin: 0;
  color: var(--ink-soft);
  font-family: var(--font-reading);
  font-size: 14px;
  font-weight: 600;
  overflow-wrap: anywhere;
}

.extras-phrases {
  display: grid;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.extras-phrases li {
  padding-bottom: 6px;
  border-bottom: 1px solid var(--line);
}

.extras-phrases li:last-child {
  border-bottom: 0;
  padding-bottom: 0;
}

.extras-phrases strong {
  color: var(--ink-soft);
  font-family: var(--font-reading);
  font-size: 14px;
  font-weight: 600;
}

.extras-phrases p {
  margin-top: 2px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}

.extras-synonyms {
  display: grid;
  gap: 8px;
}

.extras-synonym-words {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
}

.extras-pos {
  padding: 2px 6px;
  border-radius: 5px;
  background: var(--green-soft);
  color: var(--green);
  font-family: var(--font-mono);
  font-size: 9px;
  font-weight: 700;
}

.extras-chip {
  padding: 2px 8px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--surface-2);
  color: var(--ink-soft);
  font-family: var(--font-mono);
  font-size: 11px;
}

.extras-translation {
  margin-top: 3px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

.extras-more {
  margin: 0;
  color: var(--faint);
  font-size: 10px;
}
</style>
