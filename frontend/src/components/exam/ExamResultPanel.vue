<script setup lang="ts">
import { computed, ref } from 'vue'
import { ArrowRight } from '@element-plus/icons-vue'
import dayjs from 'dayjs'
import QuestionFeedback from '@/components/question/QuestionFeedback.vue'
import QuestionStem from '@/components/question/QuestionStem.vue'
import QuestionChoice from '@/components/question/QuestionChoice.vue'
import QuestionComposite from '@/components/question/QuestionComposite.vue'
import { examTypeLabel, fmtElapsed, groupByExamType, isChoiceType, isCompositeType } from '@/utils/exam'
import type { ExamResultItem, ExamSubmitResponse } from '@/types/api'

/**
 * 试卷结算面板：总分卡 + 逐题判分回顾（客观题标对错、主观题展示 AI 评语）。
 * 做题页提交后与历史成绩页共用；操作按钮由外层页面自己塞。
 */
const props = defineProps<{
  result: ExamSubmitResponse
}>()

/* ---- 按题型聚合判分结果，默认收起；标题括号内为「题数/错题数」 ---- */
const expandedTypes = ref<Record<string, boolean>>({})
const resultGroups = computed(() =>
  groupByExamType(props.result.results, (item) => item.correct === false),
)

function toggleGroup(type: string) {
  expandedTypes.value[type] = !expandedTypes.value[type]
}


function percentLabel(item: ExamResultItem): string {
  if (item.maxScore <= 0) return ''
  return `${item.score} / ${item.maxScore} 分`
}

function answerLabel(item: ExamResultItem): string {
  return item.type === 'WRITING' ? '参考范文' : item.type === 'FILL_BLANK' ? '参考答案' : '正确答案'
}

function correctFlag(item: ExamResultItem): boolean {
  return item.correct === true
}

function feedbackText(item: ExamResultItem): string {
  const parts = [item.feedback].filter(Boolean)
  return parts.join(' ')
}

function timeText(iso: string | null): string {
  return iso ? dayjs(iso).format('MM-DD HH:mm') : '—'
}
</script>

<template>
  <div class="exam-result">
    <div class="score-card card">
      <div class="score-main">
        <span>总得分</span>
        <strong>{{ result.score }}<small> / {{ result.totalScore }}</small></strong>
      </div>
      <div class="score-meta">
        <h3>{{ result.paperName }} · {{ result.tagLabel }}</h3>
        <p>
          <template v-if="result.elapsedSeconds != null">用时 {{ fmtElapsed(result.elapsedSeconds) }}</template>
          <template v-else-if="result.mode === 'PRACTICE'">练习模式 · 不限时</template>
          <template v-else>用时 —</template>
          <span v-if="result.overtime" class="overtime">超时后提交</span>
          · 提交于 {{ timeText(result.submittedAt) }}
        </p>
        <p>写作等主观题由 AI 评分，其余题目按标准答案判分。</p>
      </div>
    </div>

    <div class="result-groups answer-reader">
      <section v-for="group in resultGroups" :key="group.type" class="result-group card">
        <button
          type="button"
          class="result-group-head"
          :aria-expanded="Boolean(expandedTypes[group.type])"
          @click="toggleGroup(group.type)"
        >
          <span class="result-group-title">
            {{ group.label }}（{{ group.items.length }}/{{ group.wrongCount }}）
          </span>
          <el-icon class="result-group-chevron" :class="{ open: expandedTypes[group.type] }">
            <ArrowRight />
          </el-icon>
        </button>
        <div v-show="expandedTypes[group.type]" class="result-group-body">
          <div
            v-for="{ item, index } in group.items"
            :key="item.questionId"
            class="result-item"
          >
            <QuestionComposite
              v-if="isCompositeType(item.type) && item.subResults?.length"
              :index="index + 1"
              :type="item.type"
              :prompt="item.prompt"
              :material="item.material || ''"
              :word-bank="item.wordBank || []"
              :sub-questions="item.subResults"
              :model-value="item.yourAnswer"
              :sub-results="item.subResults"
            >
              <template #meta>
                <span class="pill">{{ examTypeLabel(item.type) }}</span>
                <span class="score-chip" :class="{ full: item.score === item.maxScore }">
                  {{ percentLabel(item) }}
                </span>
              </template>
              <p class="composite-summary">{{ item.feedback }}</p>
            </QuestionComposite>

            <QuestionChoice
              v-else-if="isChoiceType(item.type)"
              :index="index + 1"
              :prompt="item.prompt"
              :options="item.options"
              :model-value="item.yourAnswer"
              :correct-answer="item.correctAnswer"
              disabled
            >
              <template #meta>
                <span class="pill">{{ examTypeLabel(item.type) }}</span>
                <span class="score-chip" :class="{ full: item.score === item.maxScore }">
                  {{ percentLabel(item) }}
                </span>
              </template>
              <QuestionFeedback
                :correct="correctFlag(item)"
                :correct-answer="item.correctAnswer"
                :answer-label="answerLabel(item)"
                :explanation="item.explanation || feedbackText(item)"

              />
            </QuestionChoice>

            <QuestionStem v-else :index="index + 1" :prompt="item.prompt">
              <template #meta>
                <span class="pill">{{ examTypeLabel(item.type) }}</span>
                <span class="score-chip" :class="{ full: item.score === item.maxScore }">
                  {{ percentLabel(item) }}
                </span>
              </template>
              <div class="written-answer" :class="{ empty: !item.yourAnswer }">
                {{ item.yourAnswer || '（未作答）' }}
              </div>
              <QuestionFeedback
                :correct="correctFlag(item)"
                :correct-answer="item.correctAnswer"
                :answer-label="answerLabel(item)"
                :explanation="item.explanation || feedbackText(item)"
                :correct-text="item.correct === null ? '待复核' : '得分达标'"
                :wrong-text="item.correct === null ? 'AI 未评分' : '失分'"
              />
              <p v-if="item.judgedBy === 'AI'" class="ai-note">AI 评语：{{ feedbackText(item) }}</p>
            </QuestionStem>
          </div>
        </div>
      </section>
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
  font-size: 10px;
  letter-spacing: 0.08em;
}

.score-main strong {
  margin-top: 4px;
  font-family: var(--font-reading);
  font-size: 42px;
  font-weight: 600;
  letter-spacing: -0.03em;
  line-height: 1;
  color: var(--green);
}

.score-main small {
  font-size: 15px;
  color: var(--muted);
}

.score-meta h3 {
  font-family: var(--font-reading);
  font-size: 20px;
  font-weight: 600;
}

.score-meta p {
  margin-top: 5px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.6;
}

.overtime {
  margin: 0 5px;
  padding: 1px 7px;
  border-radius: 7px;
  background: var(--rose-soft);
  color: var(--rose);
  font-size: 10px;
}

.result-groups {
  display: grid;
  gap: 14px;
  margin-top: 18px;
}

.result-group {
  overflow: hidden;
}

.result-group-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  padding: 14px 22px;
  border: 0;
  background: transparent;
  color: var(--ink);
  font: inherit;
  text-align: left;
  cursor: pointer;
  transition: background 0.15s ease;
}

.result-group-head:hover {
  background: var(--surface-2);
}

.result-group-head:focus-visible {
  outline: 2px solid var(--green);
  outline-offset: -2px;
}

.result-group-title {
  font-size: 14px;
  font-weight: 600;
}

.result-group-chevron {
  flex: 0 0 auto;
  color: var(--muted);
  font-size: 14px;
  transition: transform 0.18s ease;
}

.result-group-chevron.open {
  transform: rotate(90deg);
}

.result-group-body {
  border-top: 1px solid var(--line);
}

.result-item {
  padding: 20px 22px;
}

.result-item + .result-item {
  border-top: 1px solid var(--line);
}

.score-chip {
  padding: 1px 8px;
  border-radius: 8px;
  background: var(--surface-3);
  color: var(--muted);
  font-family: var(--font-mono);
  font-size: 9px;
}

.score-chip.full {
  background: var(--green-soft);
  color: var(--green);
}

.written-answer {
  margin-top: 12px;
  padding: 12px 14px;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: var(--surface-2);
  color: var(--ink);
  font-family: var(--font-reading);
  font-size: var(--answer-written-size);
  line-height: var(--answer-written-line-height);
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.written-answer.empty {
  color: var(--faint);
}

.ai-note {
  margin-top: 8px;
  color: var(--muted);
  font-size: var(--answer-ai-note-size);
  line-height: var(--answer-feedback-line-height);
}

.composite-summary {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px dashed var(--line);
  color: var(--muted);
  font-size: var(--answer-summary-size);
  line-height: var(--answer-feedback-line-height);
}

@media (max-width: 720px) {
  .score-card {
    flex-direction: column;
    align-items: flex-start;
    gap: 14px;
  }

  .score-main {
    justify-items: start;
    padding: 0;
    border-right: 0;
  }
}
</style>
