<script setup lang="ts">
import QuestionComposite from '@/components/question/QuestionComposite.vue'
import {
  DEFAULT_ANSWER_FONT_SIZE,
  MAX_ANSWER_FONT_SIZE,
  MIN_ANSWER_FONT_SIZE,
  useAnswerFontSize,
} from '@/composables/useAnswerFontSize'
import type { ExamSubQuestionView } from '@/types/api'

const { size, setSize, reset } = useAnswerFontSize()

const scaleMarks = [
  { value: MIN_ANSWER_FONT_SIZE, label: '小' },
  { value: DEFAULT_ANSWER_FONT_SIZE, label: '标准' },
  { value: 21, label: '大' },
  { value: MAX_ANSWER_FONT_SIZE, label: '特大' },
]

const previewMaterial = `A database transaction groups several SQL statements into one unit. If every statement succeeds, the database commits the transaction and makes the changes permanent. If one statement fails, the whole transaction rolls back.`

const previewSubQuestions: ExamSubQuestionView[] = [
  {
    stem: 'What does the word "commit" most probably mean in the passage?',
    options: ['提交', '回滚', '锁定', '删除'],
  },
  {
    stem: 'If one statement fails, the whole transaction will ____.',
    options: [],
  },
]

function markPosition(value: number): string {
  const ratio = (value - MIN_ANSWER_FONT_SIZE) / (MAX_ANSWER_FONT_SIZE - MIN_ANSWER_FONT_SIZE)
  return `${ratio * 100}%`
}

function onSlide(value: number | number[]) {
  const next = Array.isArray(value) ? value[0] : value
  if (typeof next === 'number') setSize(next)
}
</script>

<template>
  <div class="page display-settings-page">
    <header class="page-header">
      <div>
        <p class="eyebrow">DISPLAY</p>
        <h1 class="page-title">显示设置</h1>
        <p class="page-subtitle">
          调整题目作答区域的文字大小。设置会立即生效并保存在当前浏览器，应用于试卷练习、考试、概念练习和结果回顾。
        </p>
      </div>
    </header>

    <section class="card settings-card">
      <div class="section-head">
        <div>
          <p class="eyebrow">ANSWER TYPOGRAPHY</p>
          <h2 class="section-title">答题文字大小</h2>
        </div>
        <span class="pill green">{{ size }}px</span>
      </div>

      <div class="field">
        <div class="label-row">
          <label>文字大小</label>
          <strong>{{ size }}px</strong>
        </div>
        <el-slider
          :model-value="size"
          :min="MIN_ANSWER_FONT_SIZE"
          :max="MAX_ANSWER_FONT_SIZE"
          :step="1"
          :show-tooltip="false"
          @update:model-value="onSlide"
        />
        <div class="slider-scale" aria-hidden="true">
          <span
            v-for="mark in scaleMarks"
            :key="mark.value"
            :class="{ active: size === mark.value }"
            :style="{ left: markPosition(mark.value) }"
          >
            {{ mark.value }}px · {{ mark.label }}
          </span>
        </div>
      </div>

      <div class="setting-actions">
        <span>拖动后自动保存，无需点击保存。</span>
        <el-button text :disabled="size === DEFAULT_ANSWER_FONT_SIZE" @click="reset">
          恢复默认（{{ DEFAULT_ANSWER_FONT_SIZE }}px）
        </el-button>
      </div>

      <div class="preview-section">
        <div class="section-head">
          <div>
            <p class="eyebrow">LIVE PREVIEW</p>
            <h2 class="section-title small-title">效果预览</h2>
          </div>
          <span class="pill">示例题目</span>
        </div>
        <p class="preview-caption">
          下方预览与真实题目使用同一套字号规则；拖动滑块可实时查看题干、材料、选项和填空的显示效果。
        </p>
        <div class="preview-panel answer-reader">
          <QuestionComposite
            :index="1"
            prompt="阅读下面的材料，完成后面的小题。"
            :material="previewMaterial"
            :sub-questions="previewSubQuestions"
            model-value=""
            disabled
          />
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.display-settings-page {
  max-width: 880px;
  margin: 0 auto;
}

.settings-card {
  padding: 24px;
}

.field {
  margin-top: 22px;
}

.label-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 6px;
}

.label-row label {
  color: var(--ink-soft);
  font-size: 11px;
  font-weight: 700;
}

.label-row strong {
  color: var(--green);
  font-family: var(--font-mono);
  font-size: 12px;
}

.slider-scale {
  position: relative;
  height: 20px;
  margin-top: 4px;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 10px;
}

.slider-scale span {
  position: absolute;
  top: 0;
  transform: translateX(-50%);
  white-space: nowrap;
}

.slider-scale span:first-child {
  transform: translateX(0);
}

.slider-scale span:last-child {
  transform: translateX(-100%);
}

.slider-scale span.active {
  color: var(--green);
  font-weight: 700;
}

.setting-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px dashed var(--line);
  color: var(--muted);
  font-size: 12px;
}

.preview-section {
  margin-top: 26px;
  padding-top: 22px;
  border-top: 1px dashed var(--line);
}

.small-title {
  font-size: 19px;
}

.preview-caption {
  margin-top: 10px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.7;
}

.preview-panel {
  margin-top: 14px;
  padding: 20px 22px;
  border: 1px dashed var(--line-strong);
  border-radius: 14px;
  background: var(--bg);
}

@media (max-width: 680px) {
  .settings-card {
    padding: 18px;
  }

  .setting-actions {
    align-items: flex-start;
    flex-direction: column;
  }

  .preview-panel {
    padding: 14px;
  }

  .slider-scale {
    font-size: 9px;
  }
}
</style>
