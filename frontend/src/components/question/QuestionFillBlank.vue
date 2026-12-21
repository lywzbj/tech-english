<script setup lang="ts">
import QuestionStem from '@/components/question/QuestionStem.vue'

/**
 * 填空题：题干（含 ___ 空格）+ 单行输入框，按参考答案的多个可接受变体规则判分。
 */
withDefaults(
  defineProps<{
    prompt: string
    index?: number
    modelValue?: string
    placeholder?: string
    disabled?: boolean
    maxlength?: number
  }>(),
  { index: 0, modelValue: '', placeholder: '填入空格的内容…', disabled: false, maxlength: 300 },
)

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()
</script>

<template>
  <QuestionStem :index="index" :prompt="prompt">
    <template v-if="$slots.meta" #meta>
      <slot name="meta" />
    </template>

    <el-input
      class="fill-input"
      :model-value="modelValue"
      :placeholder="placeholder"
      :disabled="disabled"
      :maxlength="maxlength"
      @update:model-value="emit('update:modelValue', String($event))"
    />

    <slot />
  </QuestionStem>
</template>

<style scoped>
.fill-input {
  margin-top: 14px;
  max-width: 420px;
}

.fill-input :deep(.el-input__inner) {
  font-family: var(--font-reading);
  font-size: var(--answer-input-size);
}
</style>
