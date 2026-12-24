<script setup lang="ts">
import { computed } from 'vue'
import QuestionStem from '@/components/question/QuestionStem.vue'
import { decodeCompositeAnswers, encodeCompositeAnswers, resolveAnswerMode } from '@/utils/exam'
import type { ExamSubQuestionView, ExamSubResult } from '@/types/api'

/**
 * 复合题(完形 / 阅读 / 补全对话 / 方框选词):共享材料 + 可选共享词框 + 逐小题作答。
 * 小题按 answerMode 渲染：选择、句框选择、精确填空、开放回答。
 * v-model 绑「小题答案文本数组的 JSON 串」，全部未答时为空串。
 * 传入 subResults 即进入回顾态。
 */
const props = withDefaults(
  defineProps<{
    type?: string
    prompt: string
    material: string
    wordBank?: string[]
    subQuestions: ExamSubQuestionView[]
    index?: number
    modelValue?: string
    subResults?: ExamSubResult[] | null
    disabled?: boolean
  }>(),
  { type: '', prompt: '', material: '', wordBank: () => [], subQuestions: () => [], index: 0, modelValue: '', subResults: null, disabled: false },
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

function modeOf(sub: ExamSubQuestionView): string {
  return resolveAnswerMode(props.type, sub.answerMode, sub.options, props.wordBank)
}

function bankLetter(position: number): string {
  return String.fromCharCode(65 + position)
}

function optionClass(subIndex: number, option: string): string {
  const result = subResult(subIndex)
  if (!result) return ''
  if (option === result.correctAnswer) return 'correct'
  if (option === answers.value[subIndex] && !result.correct) return 'wrong'
  return ''
}

function bankSelectClass(subIndex: number): string {
  const result = subResult(subIndex)
  if (!result) return ''
  return result.correct ? 'correct' : 'wrong'
}
</script>

<template>
  <QuestionStem :index="index" :prompt="prompt">
    <template v-if="$slots.meta" #meta>
      <slot name="meta" />
    </template>

    <div class="material-block">{{ material }}</div>

    <div v-if="wordBank && wordBank.length" class="word-bank">
      <span class="word-bank-title">{{ type === 'DIALOGUE' ? '备选句子' : '方框' }}</span>
      <ol class="word-bank-list" :class="{ lettered: type === 'DIALOGUE' }">
        <li v-for="(entry, entryIndex) in wordBank" :key="entryIndex">
          <span v-if="type === 'DIALOGUE'" class="bank-key">{{ bankLetter(entryIndex) }}.</span>
          {{ entry }}
        </li>
      </ol>
    </div>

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
          v-if="modeOf(sub) === 'CHOICE'"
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

        <el-select
          v-else-if="modeOf(sub) === 'BANK_CHOICE'"
          :model-value="answers[subIndex]"
          class="bank-select"
          :class="bankSelectClass(subIndex)"
          placeholder="从方框中选择…"
          :disabled="!interactive"
          @update:model-value="setAnswer(subIndex, String($event))"
        >
          <el-option
            v-for="(entry, entryIndex) in wordBank"
            :key="entryIndex"
            :label="`${bankLetter(entryIndex)}. ${entry}`"
            :value="entry"
          />
        </el-select>

        <el-input
          v-else-if="modeOf(sub) === 'OPEN'"
          :model-value="answers[subIndex]"
          type="textarea"
          :autosize="{ minRows: 2, maxRows: 6 }"
          class="open-input"
          placeholder="用完整句子回答问题…"
          maxlength="400"
          :disabled="!interactive"
          @update:model-value="setAnswer(subIndex, String($event))"
        />

        <el-input
          v-else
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
        <p v-if="subResult(subIndex)?.feedback && modeOf(sub) === 'OPEN'" class="sub-note ai-feedback">
          AI 评语：{{ subResult(subIndex)?.feedback }}
        </p>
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

.word-bank {
  margin-top: 12px;
  padding: 12px 14px;
  border: 1px dashed var(--green-line);
  border-radius: 10px;
  background: var(--green-soft);
}

.word-bank-title {
  display: block;
  margin-bottom: 6px;
  color: var(--muted);
  font-family: var(--font-mono);
  font-size: 10px;
  letter-spacing: 0.06em;
}

.word-bank-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 18px;
  margin: 0;
  padding: 0;
  list-style: none;
  color: var(--ink);
  font-size: var(--answer-option-size);
  line-height: 1.7;
}

.word-bank-list.lettered {
  display: grid;
  gap: 5px;
}

.bank-key {
  color: var(--green);
  font-family: var(--font-mono);
  font-size: 11px;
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

.bank-select {
  width: 100%;
  margin-top: 10px;
}

.bank-select.correct :deep(.el-select__wrapper) {
  box-shadow: 0 0 0 1px var(--green-line) inset;
  background: var(--green-soft);
}

.bank-select.wrong :deep(.el-select__wrapper) {
  box-shadow: 0 0 0 1px var(--rose-line) inset;
  background: var(--rose-soft);
}

.blank-input {
  margin-top: 10px;
  max-width: 260px;
}

.blank-input :deep(.el-input__inner),
.bank-select :deep(.el-select__selected-item) {
  font-size: var(--answer-option-size);
}

.open-input {
  margin-top: 10px;
}

.open-input :deep(.el-textarea__inner) {
  font-size: var(--answer-option-size);
  line-height: var(--answer-option-line-height);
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

.sub-note.ai-feedback {
  color: var(--ink);
}
</style>
