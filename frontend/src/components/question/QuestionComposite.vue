<script setup lang="ts">
import { computed } from 'vue'
import QuestionStem from '@/components/question/QuestionStem.vue'
import { decodeCompositeAnswers, encodeCompositeAnswers } from '@/utils/exam'
import type { ExamSubQuestionView, ExamSubResult } from '@/types/api'

/**
 * 复合题(完形填空 / 阅读理解):共享材料 + 逐小题作答。
 * 小题 options 非空 = 选择型(radio),为空 = 填空型(单行输入)。
 * v-model 绑「小题答案文本数组的 JSON 串」(与单题的 answers[qid]: string 模型兼容,
 * 全部未答时为空串)。传入 subResults 即进入回顾态:逐小题标对错并展示参考答案。
 */
const props = withDefaults(
  defineProps<{
    prompt: string
    material: string
    subQuestions: ExamSubQuestionView[]
    index?: number
    modelValue?: string
    /** 判分后传入逐小题结果;为空表示仍在作答 */
    subResults?: ExamSubResult[] | null
    /** 禁用作答（例如练习模式已标记不会做） */
    disabled?: boolean
  }>(),
  { index: 0, modelValue: '', subResults: null, disabled: false },
)

const emit = defineEmits<{
  'update:modelValue': [answers: string]
}>()

const reviewing = computed(() => Boolean(props.subResults?.length))
const interactive = computed(() => !reviewing.value && !props.disabled)

const answers = computed<string[]>(() => {
  const decoded = decodeCompositeAnswers(props.modelValue)
  return props.subQuestions.map((_, i) => decoded[i] ?? '')
})

function setAnswer(position: number, value: string) {
  if (!interactive.value) return
  const next = [...answers.value]
  next[position] = value
  emit('update:modelValue', encodeCompositeAnswers(next))
}

function subResult(position: number): ExamSubResult | undefined {
  return props.subResults?.[position]
}

/** 回顾态:正确项标绿,选错的当前项标红(与 QuestionChoice 一致)。 */
function optionClass(subIndex: number, option: string): string {
  const result = subResult(subIndex)
  if (!result) return ''
  if (option === result.correctAnswer) return 'correct'
  if (option === answers.value[subIndex] && !result.correct) return 'wrong'
  return ''
}
</script>

<template>
  <QuestionStem :index="index" :prompt="prompt">
    <template v-if="$slots.meta" #meta>
      <slot name="meta" />
    </template>

    <div class="material-block">{{ material }}</div>

    <ol class="sub-list">
      <li v-for="(sub, subIndex) in subQuestions" :key="subIndex" class="sub-row">
        <div class="sub-head">
          <span class="sub-number">{{ sub.stem || `第 ${subIndex + 1} 小题` }}</span>
          <span v-if="subResult(subIndex)" class="sub-score" :class="{ right: subResult(subIndex)?.correct }">
            {{ subResult(subIndex)?.correct ? '✓' : '✗' }}
            {{ subResult(subIndex)?.score }} / {{ subResult(subIndex)?.maxScore }} 分
          </span>
        </div>

        <el-radio-group
          v-if="sub.options.length"
          :model-value="answers[subIndex]"
          class="option-list"
          :disabled="!interactive"
          @update:model-value="setAnswer(subIndex, String($event))"
        >
          <el-radio
            v-for="option in sub.options"
            :key="option"
            :value="option"
            class="option"
            :class="optionClass(subIndex, option)"
          >
            {{ option }}
          </el-radio>
        </el-radio-group>

        <template v-else>
          <el-input
            :model-value="answers[subIndex]"
            class="blank-input"
            placeholder="填入空格的内容…"
            maxlength="200"
            :disabled="!interactive"
            @update:model-value="setAnswer(subIndex, String($event))"
          />
          <p v-if="subResult(subIndex)" class="sub-note">
            参考答案：{{ subResult(subIndex)?.correctAnswer || '—' }}
          </p>
        </template>

        <p v-if="subResult(subIndex)?.explanation" class="sub-note explain">
          {{ subResult(subIndex)?.explanation }}
        </p>
      </li>
    </ol>

    <slot />
  </QuestionStem>
</template>

<style scoped>
.material-block {
  margin-top: 14px;
  padding: var(--answer-material-padding);
  max-height: var(--answer-material-max-height);
  overflow-y: auto;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-2);
  color: var(--ink);
  font-family: var(--font-reading);
  font-size: var(--answer-material-size);
  line-height: var(--answer-material-line-height);
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.sub-list {
  display: grid;
  gap: var(--answer-sub-list-gap);
  margin: var(--answer-sub-list-margin-top) 0 0;
  padding: 0;
  list-style: none;
}

.sub-row {
  padding: var(--answer-sub-row-padding);
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface);
}

.sub-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
}

.sub-number {
  color: var(--ink);
  font-size: var(--answer-sub-stem-size);
  font-weight: 500;
  line-height: var(--answer-sub-stem-line-height);
}

.sub-score {
  flex: 0 0 auto;
  padding: 1px 8px;
  border-radius: 8px;
  background: var(--rose-soft);
  color: var(--rose);
  font-family: var(--font-mono);
  font-size: 10px;
}

.sub-score.right {
  background: var(--green-soft);
  color: var(--green);
}

.option-list {
  display: grid;
  gap: var(--answer-option-list-gap);
  margin-top: var(--answer-sub-option-list-margin-top);
}

.option {
  --el-radio-font-size: var(--answer-sub-option-size);
  width: 100%;
  min-height: var(--answer-sub-option-min-height);
  margin: 0;
  padding: var(--answer-sub-option-padding);
  border: 1px solid var(--line);
  border-radius: 9px;
  background: var(--surface-2);
  font-size: var(--answer-sub-option-size);
  line-height: var(--answer-option-line-height);
  transition: 150ms ease;
}

.option:hover {
  border-color: var(--green-2);
}

.option.correct {
  border-color: var(--green-line);
  background: var(--green-soft);
}

.option.wrong {
  border-color: var(--rose-line);
  background: var(--rose-soft);
}

.blank-input {
  margin-top: 10px;
  max-width: 260px;
}

.blank-input :deep(.el-input__inner) {
  font-size: var(--answer-option-size);
}

.sub-note {
  margin-top: 8px;
  color: var(--muted);
  font-size: var(--answer-note-size);
  line-height: var(--answer-note-line-height);
}

.sub-note.explain {
  color: var(--faint);
  font-size: var(--answer-small-note-size);
}
</style>
