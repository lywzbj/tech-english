<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { TopicCreateRequest } from '@/types/api'

/**
 * 从阅读笔记创建语法闯关知识点：表单预填 AI 提炼的知识点名/摘要/CEFR，
 * 用户确认后提交；父组件补充 FROM_READING 来源与文章/句子溯源。
 */
const props = defineProps<{
  modelValue: boolean
  prefill: { title: string; summary: string; cefrLevel: string } | null
  saving: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [open: boolean]
  submit: [body: TopicCreateRequest]
}>()

const CEFR_LEVELS = ['A1', 'A2', 'B1', 'B2', 'C1', 'C2']
const SLUG_PATTERN = /^[a-z0-9]+(?:-[a-z0-9]+)*$/

const title = ref('')
const summary = ref('')
const cefrLevel = ref('B1')
const slug = ref('')
const contentMd = ref('')
const error = ref('')

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

function normalizeCefr(value?: string): string {
  const upper = (value || '').toUpperCase()
  return CEFR_LEVELS.includes(upper) ? upper : 'B1'
}

/** 中文标题无法生成合法 slug，退化为带时间戳的占位（用户仍可修改）。 */
function slugifyTitle(value: string): string {
  const base = value
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
  return base.length >= 3 ? base : `reading-point-${Date.now().toString(36)}`
}

watch(
  () => props.modelValue,
  (open) => {
    if (!open) return
    title.value = props.prefill?.title ?? ''
    summary.value = props.prefill?.summary ?? ''
    cefrLevel.value = normalizeCefr(props.prefill?.cefrLevel)
    slug.value = slugifyTitle(title.value)
    contentMd.value = ''
    error.value = ''
  },
)

function submit() {
  if (props.saving) return
  const cleanSlug = slug.value.trim().toLowerCase()
  if (!title.value.trim() || !summary.value.trim()) {
    error.value = '知识点名称和一句话说明都要填。'
    return
  }
  if (cleanSlug.length < 3 || !SLUG_PATTERN.test(cleanSlug)) {
    error.value = '标识符只允许小写字母、数字和单个连字符，至少 3 位。'
    return
  }
  error.value = ''
  emit('submit', {
    slug: cleanSlug,
    title: title.value.trim(),
    summary: summary.value.trim(),
    cefrLevel: cefrLevel.value,
    contentMd: contentMd.value.trim() || undefined,
  })
}
</script>

<template>
  <el-dialog v-model="visible" width="min(480px, 92vw)" :close-on-click-modal="false">
    <template #header>
      <strong class="grammar-title">加入语法闯关</strong>
    </template>

    <p class="grammar-intro">
      会创建一个新的语法知识点并挂上本篇阅读的来源。创建后打开语法课，就能用现有 AI 出题流程练习这个点。
    </p>

    <el-form label-position="top" class="grammar-form">
      <el-form-item label="知识点名称">
        <el-input v-model="title" maxlength="120" placeholder="例如：定语从句" />
      </el-form-item>
      <el-form-item label="一句话说明">
        <el-input
          v-model="summary"
          type="textarea"
          :rows="2"
          maxlength="500"
          show-word-limit
          placeholder="这个语法点解决什么问题"
        />
      </el-form-item>
      <div class="grammar-row">
        <el-form-item label="标识符">
          <el-input v-model="slug" maxlength="60" placeholder="relative-clauses" />
        </el-form-item>
        <el-form-item label="CEFR 等级">
          <el-select v-model="cefrLevel" class="cefr-select">
            <el-option v-for="level in CEFR_LEVELS" :key="level" :label="level" :value="level" />
          </el-select>
        </el-form-item>
      </div>
      <el-form-item label="讲义（可选，留空用占位模板）">
        <el-input
          v-model="contentMd"
          type="textarea"
          :rows="3"
          maxlength="20000"
          placeholder="可以先留空，之后在语法课里补"
        />
      </el-form-item>
    </el-form>

    <p v-if="error" class="grammar-error">{{ error }}</p>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">创建并进入语法课</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.grammar-title {
  font-size: 16px;
}

.grammar-intro {
  margin-bottom: 12px;
  color: var(--muted);
  font-size: 12.5px;
  line-height: 1.65;
}

.grammar-form :deep(.el-form-item) {
  margin-bottom: 12px;
}

.grammar-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 120px;
  gap: 10px;
}

.cefr-select {
  width: 100%;
}

.grammar-error {
  margin-top: 4px;
  padding: 8px 10px;
  border-radius: 7px;
  background: var(--rose-soft);
  color: var(--rose);
  font-size: 12px;
  line-height: 1.55;
}
</style>
