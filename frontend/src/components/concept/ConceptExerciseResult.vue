<script setup lang="ts">
import dayjs from 'dayjs'
import QuestionChoice from '@/components/question/QuestionChoice.vue'
import QuestionComposite from '@/components/question/QuestionComposite.vue'
import QuestionFeedback from '@/components/question/QuestionFeedback.vue'
import QuestionStem from '@/components/question/QuestionStem.vue'
import { examTypeLabel, isChoiceType, isCompositeType } from '@/utils/exam'
import type { ConceptExerciseResultItem, ConceptExerciseSubmitResponse } from '@/types/api'

/**
 * 概念习题结算：总分卡 + 逐题回顾。
 * 复合题复用 QuestionComposite 的小题回顾态；造句/改写展示 AI 评语与参考答案。
 */
defineProps<{
  result: ConceptExerciseSubmitResponse
}>()

function scoreLabel(item: ConceptExerciseResultItem): string {
  return `${item.score} / ${item.maxScore} 分`
}

function answerLabel(item: ConceptExerciseResultItem): string {
  return item.type === 'PRODUCE' || item.type === 'TRANSFORM' ? '参考答案' : '正确答案'
}

function submittedLabel(value: string): string {
  return dayjs(value).format('YYYY-MM-DD HH:mm')
}
</script>

<template>
  <div class="concept-result">
    <div class="score-card card">
      <div class="score-main">
        <span>正确率</span>
        <strong>{{ result.percent }}<small>%</small></strong>
      </div>
      <div class="score-meta">
        <h3>答对 {{ result.correctQuestions }} / {{ result.totalQuestions }} 题</h3>
        <p>得分 {{ result.score }} / {{ result.maxScore }}（完形、阅读按小题计分）</p>
        <p>提交于 {{ submittedLabel(result.submittedAt) }}</p>
      </div>
    </div>

    <div v-if="result.warning" class="warning-bar">
      {{ result.warning }}
    </div>

    <div class="result-list">
      <div v-for="(item, i) in result.results" :key="item.index" class="result-item card">
        <QuestionComposite
          v-if="isCompositeType(item.type) && item.subResults?.length"
          :index="i + 1"
          :prompt="item.prompt"
          :material="item.material || ''"
          :sub-questions="item.subResults"
          :model-value="item.yourAnswer"
          :sub-results="item.subResults"
        >
          <template #meta>
            <span class="pill">{{ examTypeLabel(item.type) }}</span>
            <span v-if="item.subPoint" class="pill subpoint-pill">细分 · {{ item.subPoint }}</span>
            <span class="score-chip" :class="{ full: item.correct }">{{ scoreLabel(item) }}</span>
          </template>
          <p class="composite-summary">{{ item.feedback }}</p>
        </QuestionComposite>

        <QuestionChoice
          v-else-if="isChoiceType(item.type)"
          :index="i + 1"
          :prompt="item.prompt"
          :options="item.options"
          :model-value="item.yourAnswer"
          :correct-answer="item.correctAnswer"
          disabled
        >
          <template #meta>
            <span class="pill">{{ examTypeLabel(item.type) }}</span>
            <span v-if="item.subPoint" class="pill subpoint-pill">细分 · {{ item.subPoint }}</span>
            <span class="score-chip" :class="{ full: item.correct }">{{ scoreLabel(item) }}</span>
          </template>
          <QuestionFeedback
            :correct="item.correct"
            :correct-answer="item.correctAnswer"
            :answer-label="answerLabel(item)"
            :explanation="item.explanation || item.feedback"
          />
        </QuestionChoice>

        <QuestionStem v-else :index="i + 1" :prompt="item.prompt">
          <template #meta>
            <span class="pill">{{ examTypeLabel(item.type) }}</span>
            <span v-if="item.subPoint" class="pill subpoint-pill">细分 · {{ item.subPoint }}</span>
            <span class="score-chip" :class="{ full: item.correct }">{{ scoreLabel(item) }}</span>
          </template>
          <div class="written-answer" :class="{ empty: !item.yourAnswer }">
            {{ item.yourAnswer || '（未作答）' }}
          </div>
          <QuestionFeedback
            :correct="item.correct"
            :correct-answer="item.correctAnswer"
            :answer-label="answerLabel(item)"
            :explanation="item.explanation"
          />
          <p v-if="item.judgedBy === 'AI' && item.feedback" class="ai-note">
            {{ item.yourAnswer ? 'AI 评语' : '提示' }}：{{ item.feedback }}
          </p>
        </QuestionStem>
      </div>
    </div>

    <slot />
  </div>
</template>

<style scoped>
.score-card {
  display: flex;
  align-items: center;
  gap: 26px;
  padding: 22px 26px;
}

.score-main {
  display: grid;
  justify-items: center;
  padding-right: 24px;
  border-right: 1px solid var(--line);
}

.score-main > span {
  color: var(--muted);
  font-family: var(--font-mono);
  font-size: 11px;
  letter-spacing: 0.08em;
}

.score-main strong {
  margin-top: 4px;
  color: var(--green);
  font-family: var(--font-reading);
  font-size: 42px;
  font-weight: 600;
  letter-spacing: -0.03em;
  line-height: 1;
}

.score-main small {
  color: var(--muted);
  font-size: 15px;
}

.score-meta h3 {
  font-family: var(--font-reading);
  font-size: 20px;
  font-weight: 600;
}

.score-meta p {
  margin-top: 5px;
  color: var(--muted);
  font-size: 13px;
  line-height: 1.7;
}

.warning-bar {
  margin-top: 12px;
  padding: 11px 14px;
  border: 1px solid var(--amber-line);
  border-radius: var(--radius-sm);
  background: var(--amber-soft);
  color: var(--amber-text);
  font-size: 13px;
  line-height: 1.7;
}

.result-list {
  display: grid;
  gap: 14px;
  margin-top: 18px;
}

.result-item {
  padding: 22px 26px;
}

/* 结算/历史回顾与做题页保持一致的可读字号。 */
.result-item :deep(.question-shell .q-number) {
  width: 32px;
  height: 32px;
  font-size: 11px;
}

.result-item :deep(.question-shell .q-prompt) {
  font-size: 17px;
  line-height: 1.75;
}

.result-item :deep(.option-list .option) {
  --el-radio-font-size: 16px;
  min-height: 44px;
  padding: 10px 14px;
  font-size: 16px;
  line-height: 1.55;
}

.result-item :deep(.sub-row .option) {
  --el-radio-font-size: 15.5px;
  min-height: 42px;
  padding: 9px 13px;
  font-size: 15.5px;
}

.result-item :deep(.material-block) {
  max-height: 460px;
  padding: 16px 20px;
  font-size: 16px;
  line-height: 1.9;
}

.result-item :deep(.sub-number) {
  font-size: 16px;
  line-height: 1.7;
}

.result-item :deep(.sub-note) {
  font-size: 13px;
  line-height: 1.7;
}

.result-item :deep(.sub-note.explain) {
  font-size: 12.5px;
  line-height: 1.7;
}

.result-item :deep(.answer-input .el-textarea__inner) {
  font-size: 16px;
  line-height: 1.7;
}

.result-item :deep(.question-shell .feedback-line) {
  font-size: 13px;
}

.result-item :deep(.question-shell .answer-feedback > p) {
  font-size: 13px;
  line-height: 1.7;
}

.result-item :deep(.question-shell .option-notes li) {
  font-size: 12.5px;
  line-height: 1.65;
}

.score-chip {
  padding: 1px 8px;
  border-radius: 8px;
  background: var(--surface-3);
  color: var(--muted);
  font-family: var(--font-mono);
  font-size: 10px;
}

.score-chip.full {
  background: var(--green-soft);
  color: var(--green);
}

.subpoint-pill {
  background: var(--surface-2);
  color: var(--muted);
}

.written-answer {
  margin-top: 12px;
  padding: 13px 16px;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: var(--surface-2);
  color: var(--ink);
  font-family: var(--font-reading);
  font-size: 15.5px;
  line-height: 1.8;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.written-answer.empty {
  color: var(--faint);
}

.ai-note {
  margin-top: 8px;
  color: var(--muted);
  font-size: 13px;
  line-height: 1.7;
}

.composite-summary {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px dashed var(--line);
  color: var(--muted);
  font-size: 13.5px;
  line-height: 1.7;
}

@media (max-width: 720px) {
  .score-card {
    align-items: flex-start;
    flex-direction: column;
    gap: 14px;
  }

  .score-main {
    justify-items: start;
    padding: 0;
    border-right: 0;
  }
}
</style>
