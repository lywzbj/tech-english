<script setup lang="ts">
import QuestionFeedback from '@/components/question/QuestionFeedback.vue'
import type { WordFormSessionResult } from '@/types/api'

defineProps<{
  result: WordFormSessionResult
}>()

function fmtDuration(seconds: number): string {
  if (seconds < 60) return `${seconds} 秒`
  return `${Math.floor(seconds / 60)} 分 ${String(seconds % 60).padStart(2, '0')} 秒`
}
</script>

<template>
  <div class="word-form-result">
    <div class="score-card card">
      <div class="score-main">
        <span>正确率</span>
        <strong>{{ result.percent }}<small>%</small></strong>
      </div>
      <div class="score-meta">
        <div class="result-tags">
          <span class="pill green">{{ result.modeLabel }}</span>
          <span v-if="result.categoryLabel" class="pill">{{ result.categoryLabel }}</span>
          <span class="pill amber">{{ result.levelLabel }}</span>
        </div>
        <h3>答对 {{ result.correctCount }} / {{ result.totalQuestions }} 题</h3>
        <p>用时 {{ fmtDuration(result.durationSeconds) }}；每题 1 分，答错自动进入错题本。</p>
      </div>
    </div>

    <div class="category-summary">
      <span
        v-for="category in result.byCategory"
        :key="category.category"
        class="pill"
        :class="{ green: category.correct === category.total }"
      >
        {{ category.label }} {{ category.correct }} / {{ category.total }}
      </span>
    </div>

    <div class="result-list">
      <div
        v-for="(item, index) in result.results"
        :key="item.itemId"
        class="result-item card"
      >
        <div class="result-head">
          <span class="result-index">{{ String(index + 1).padStart(2, '0') }}</span>
          <span class="pill">{{ item.categoryLabel }}</span>
          <span class="result-verdict" :class="{ ok: item.correct }">
            {{ item.correct ? '正确' : '错误' }}
          </span>
        </div>
        <h4>{{ item.prompt }}</h4>
        <p v-if="!item.correct" class="your-wrong">
          你的答案：<strong>{{ item.yourAnswer || '（未作答）' }}</strong>
        </p>
        <QuestionFeedback
          :correct="item.correct"
          :correct-answer="item.correctAnswer"
          :explanation="item.explanation"
        />
        <p v-if="item.example" class="example-line">
          <span>例句</span>{{ item.example }}
        </p>
      </div>
    </div>

    <slot />
  </div>
</template>

<style scoped>
.word-form-result {
  display: grid;
  gap: 14px;
}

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

.result-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 8px;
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

.category-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.result-list {
  display: grid;
  gap: 10px;
  margin-top: 4px;
}

.result-item {
  padding: 18px 20px;
}

.result-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.result-index {
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
}

.result-verdict {
  margin-left: auto;
  color: var(--rose);
  font-size: 10px;
  font-weight: 600;
}

.result-verdict.ok {
  color: var(--green);
}

.result-item h4 {
  margin-top: 10px;
  font-family: var(--font-reading);
  font-size: 17px;
  font-weight: 500;
  line-height: 1.5;
}

.your-wrong {
  margin-top: 8px;
  color: var(--muted);
  font-size: 11px;
}

.your-wrong strong {
  color: var(--rose);
  font-family: var(--font-reading);
  font-size: 15px;
  overflow-wrap: anywhere;
}

.example-line {
  margin-top: 8px;
  padding: 9px 12px;
  border-left: 2px solid var(--line);
  color: var(--muted);
  font-size: 11px;
  line-height: 1.7;
}

.example-line span {
  margin-right: 8px;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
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
