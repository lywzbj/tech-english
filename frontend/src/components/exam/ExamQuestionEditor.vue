<script setup lang="ts">
import { onMounted } from 'vue'
import { Delete } from '@element-plus/icons-vue'
import { isCompositeType } from '@/utils/exam'
import {
  newSubQuestion,
  normalizeQuestionForType,
  normalizeSubQuestionForType,
  syncCompositeScore,
} from '@/utils/examQuestion'
import type { ExamAnswerMode, ExamQuestionContent, ExamSubQuestionDraft } from '@/types/api'

const props = withDefaults(
  defineProps<{
    item: ExamQuestionContent
    index?: number | null
    typeLocked?: boolean
    removable?: boolean
    warnings?: string[]
  }>(),
  {
    index: null,
    typeLocked: false,
    removable: false,
    warnings: () => [],
  },
)

const emit = defineEmits<{ remove: [] }>()

const typeOptions = [
  { value: 'MCQ', label: '单选题' },
  { value: 'TRUE_FALSE', label: '判断题' },
  { value: 'FILL_BLANK', label: '填空题' },
  { value: 'WRITING', label: '写作题' },
  { value: 'CLOZE', label: '完形填空' },
  { value: 'READING', label: '阅读理解' },
  { value: 'DIALOGUE', label: '补全对话' },
  { value: 'WORD_FORM', label: '方框选词填空' },
]

const subModeOptions: Record<string, Array<{ value: ExamAnswerMode; label: string }>> = {
  CLOZE: [
    { value: 'CHOICE', label: '选择' },
    { value: 'FILL', label: '填空' },
  ],
  READING: [
    { value: 'CHOICE', label: '选择' },
    { value: 'FILL', label: '填空' },
    { value: 'OPEN', label: '开放回答（AI 判分）' },
  ],
  DIALOGUE: [
    { value: 'BANK_CHOICE', label: '句框选择' },
    { value: 'FILL', label: '直接填空' },
  ],
  WORD_FORM: [{ value: 'FILL', label: '填空' }],
}

function subsOf(item: ExamQuestionContent): ExamSubQuestionDraft[] {
  if (!item.subQuestions) item.subQuestions = []
  return item.subQuestions
}

function bankOf(item: ExamQuestionContent): string[] {
  if (!item.wordBank) item.wordBank = []
  return item.wordBank
}

function materialPlaceholder(type: string): string {
  if (type === 'DIALOGUE') return '对话原文（挖空处写 ___1___）'
  if (type === 'WORD_FORM') return '短文原文（挖空处写 ___1___）'
  return '共享材料（完形短文 / 阅读文章原文）'
}

function addSubQuestion(item: ExamQuestionContent) {
  const mode: ExamAnswerMode = item.type === 'DIALOGUE'
    ? (bankOf(item).some((word) => word.trim()) ? 'BANK_CHOICE' : 'FILL')
    : 'FILL'
  subsOf(item).push(newSubQuestion(mode))
  normalizeSubQuestionForType(item, subsOf(item)[subsOf(item).length - 1])
  syncCompositeScore(item)
}

function removeSubQuestion(item: ExamQuestionContent, index: number) {
  subsOf(item).splice(index, 1)
  syncCompositeScore(item)
}

function onSubModeChange(item: ExamQuestionContent, sub: ExamSubQuestionDraft) {
  normalizeSubQuestionForType(item, sub)
  sub.answer = ''
}

function addSubOption(item: ExamQuestionContent, index: number) {
  subsOf(item)[index].options.push('')
}

function removeSubOption(item: ExamQuestionContent, index: number, optionIndex: number) {
  const sub = subsOf(item)[index]
  const [removed] = sub.options.splice(optionIndex, 1)
  if (removed && sub.answer === removed) sub.answer = ''
}

function addBankItem(item: ExamQuestionContent) {
  bankOf(item).push('')
}

function removeBankItem(item: ExamQuestionContent, index: number) {
  const bank = bankOf(item)
  const [removed] = bank.splice(index, 1)
  if (removed) {
    for (const sub of subsOf(item)) {
      if (sub.answerMode === 'BANK_CHOICE' && sub.answer === removed) sub.answer = ''
    }
  }
}

function onTypeChange(item: ExamQuestionContent) {
  normalizeQuestionForType(item)
}

function addOption(item: ExamQuestionContent) {
  item.options.push('')
}

function removeOption(item: ExamQuestionContent, index: number) {
  const [removed] = item.options.splice(index, 1)
  if (removed && item.answer === removed) item.answer = ''
}

onMounted(() => {
  if (isCompositeType(props.item.type)) normalizeQuestionForType(props.item)
})
</script>

<template>
  <div class="question-editor">
    <div class="editor-top">
      <span v-if="index != null" class="q-index">{{ index }}</span>
      <el-select
        v-model="item.type"
        class="type-select"
        :disabled="typeLocked"
        @change="onTypeChange(item)"
      >
        <el-option v-for="option in typeOptions" :key="option.value" :label="option.label" :value="option.value" />
      </el-select>
      <el-input-number
        v-model="item.score"
        :min="0.5"
        :max="100"
        :step="1"
        :precision="1"
        class="score-input"
        :disabled="isCompositeType(item.type)"
      />
      <span class="unit">{{ isCompositeType(item.type) ? '分（Σ小题）' : '分' }}</span>
      <el-button
        v-if="removable"
        class="editor-remove"
        text
        type="danger"
        :icon="Delete"
        @click="emit('remove')"
      />
    </div>

    <el-input
      v-model="item.prompt"
      type="textarea"
      :autosize="{ minRows: 2, maxRows: 8 }"
      placeholder="题干"
    />

    <template v-if="isCompositeType(item.type)">
      <el-input
        v-model="item.material"
        type="textarea"
        :autosize="{ minRows: 4, maxRows: 16 }"
        :placeholder="materialPlaceholder(item.type)"
      />

      <template v-if="item.type === 'DIALOGUE' || item.type === 'WORD_FORM'">
        <div class="bank-head">
          <span class="bank-title">{{ item.type === 'DIALOGUE' ? '句框（备选句子）' : '方框（所给单词）' }}</span>
          <el-button size="small" plain @click="addBankItem(item)">+ 添加一项</el-button>
        </div>
        <div class="bank-list">
          <div v-for="(_entry, bankIndex) in bankOf(item)" :key="bankIndex" class="option-row">
            <el-input
              v-model="item.wordBank![bankIndex]"
              :placeholder="item.type === 'DIALOGUE' ? '备选句子（不要写 A. 前缀）' : '原形单词'"
            />
            <el-button
              text
              type="danger"
              :icon="Delete"
              @click="removeBankItem(item, bankIndex)"
            />
          </div>
        </div>
      </template>

      <div class="sub-edit-list">
        <div v-for="(sub, subIndex) in item.subQuestions || []" :key="subIndex" class="sub-edit">
          <div class="sub-edit-head">
            <span class="sub-edit-index">小题 {{ subIndex + 1 }}</span>
            <el-input
              v-model="sub.stem"
              :placeholder="item.type === 'READING' ? '小题问题' : '空号或简短标签（如 1 / 41）'"
            />
            <el-input-number
              v-model="sub.score"
              :min="0.5"
              :max="100"
              :step="1"
              :precision="1"
              class="score-input"
              @change="syncCompositeScore(item)"
            />
            <el-button
              text
              type="danger"
              :icon="Delete"
              :disabled="(item.subQuestions?.length ?? 0) <= 1"
              @click="removeSubQuestion(item, subIndex)"
            />
          </div>

          <div v-if="item.type === 'WORD_FORM'" class="sub-mode-fixed">填空：学生填写方框单词的适当形式</div>
          <el-select
            v-else
            v-model="sub.answerMode"
            class="full-width mode-select"
            placeholder="作答方式"
            @change="onSubModeChange(item, sub)"
          >
            <el-option
              v-for="mode in subModeOptions[item.type] || []"
              :key="mode.value"
              :label="mode.label"
              :value="mode.value"
            />
          </el-select>

          <template v-if="sub.answerMode === 'CHOICE'">
            <div v-for="(_option, optionIndex) in sub.options" :key="optionIndex" class="option-row">
              <el-input v-model="sub.options[optionIndex]" placeholder="选项内容" />
              <el-button
                text
                type="danger"
                :icon="Delete"
                :disabled="sub.options.length <= 2"
                @click="removeSubOption(item, subIndex, optionIndex)"
              />
            </div>
            <el-button size="small" plain @click="addSubOption(item, subIndex)">+ 添加选项</el-button>
            <el-select v-model="sub.answer" placeholder="选择正确答案" class="full-width answer-select">
              <el-option
                v-for="option in sub.options.filter((o) => o.trim())"
                :key="option"
                :label="option"
                :value="option"
              />
            </el-select>
          </template>

          <template v-else-if="sub.answerMode === 'BANK_CHOICE'">
            <el-select v-model="sub.answer" placeholder="从上方句框中选择正确答案" class="full-width answer-select">
              <el-option
                v-for="option in (item.wordBank || []).filter((o) => o.trim())"
                :key="option"
                :label="option"
                :value="option"
              />
            </el-select>
          </template>

          <template v-else-if="sub.answerMode === 'OPEN'">
            <el-input
              v-model="sub.answer"
              type="textarea"
              :autosize="{ minRows: 2, maxRows: 5 }"
              placeholder="参考答案（一句完整的话；AI 判分会接受同义表达）"
            />
          </template>

          <template v-else>
            <el-input
              v-model="sub.answer"
              :placeholder="item.type === 'WORD_FORM'
                ? '变形后的答案；多个可接受形式用 ~ 分隔'
                : '填空答案；多个可接受答案用 ~ 分隔，如 arrived~had arrived'"
            />
          </template>

          <el-input
            v-model="sub.explanation"
            type="textarea"
            :autosize="{ minRows: 1, maxRows: 3 }"
            placeholder="该小题解析（可选，判分后展示）"
          />
        </div>
      </div>
      <el-button size="small" plain @click="addSubQuestion(item)">+ 添加小题</el-button>
    </template>

    <template v-else-if="item.type === 'MCQ'">
      <div v-for="(_option, index) in item.options" :key="index" class="option-row">
        <el-input v-model="item.options[index]" placeholder="选项内容" />
        <el-button
          text
          type="danger"
          :icon="Delete"
          :disabled="item.options.length <= 2"
          @click="removeOption(item, index)"
        />
      </div>
      <el-button size="small" plain @click="addOption(item)">+ 添加选项</el-button>
      <el-select v-model="item.answer" placeholder="选择正确答案" class="full-width answer-select">
        <el-option v-for="option in item.options.filter((o) => o.trim())" :key="option" :label="option" :value="option" />
      </el-select>
    </template>

    <template v-else-if="item.type === 'TRUE_FALSE'">
      <el-radio-group v-model="item.answer">
        <el-radio value="TRUE">正确</el-radio>
        <el-radio value="FALSE">错误</el-radio>
      </el-radio-group>
    </template>

    <el-input
      v-else-if="item.type === 'FILL_BLANK'"
      v-model="item.answer"
      placeholder="填空答案；多个可接受答案用 ~ 分隔，如 arrived~had arrived"
    />

    <el-input
      v-else
      v-model="item.answer"
      type="textarea"
      :autosize="{ minRows: 3, maxRows: 10 }"
      placeholder="参考范文（AI 评分将对照它）"
    />

    <el-input
      v-if="!isCompositeType(item.type)"
      v-model="item.explanation"
      type="textarea"
      :autosize="{ minRows: 1, maxRows: 4 }"
      placeholder="解析（可选，判分后展示）"
    />

    <ul v-if="warnings.length" class="warn-list">
      <li v-for="warning in warnings" :key="warning">{{ warning }}</li>
    </ul>
  </div>
</template>

<style scoped>
.question-editor {
  display: grid;
  gap: 10px;
}

.editor-top {
  display: flex;
  align-items: center;
  gap: 10px;
}

.q-index {
  display: grid;
  place-items: center;
  flex: 0 0 auto;
  width: 26px;
  height: 26px;
  border-radius: 8px;
  background: var(--surface-3);
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 9px;
}

.type-select {
  width: 120px;
}

.score-input {
  width: 120px;
}

.editor-remove {
  margin-left: auto;
}

.unit {
  color: var(--muted);
  font-size: 11px;
}

.option-row {
  display: flex;
  gap: 8px;
  align-items: center;
}

.answer-select,
.full-width {
  width: 100%;
}

.warn-list {
  margin: 0;
  padding: 0 0 0 18px;
  color: var(--amber-text, #b45309);
  font-size: 11px;
  line-height: 1.7;
}

.bank-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.bank-title {
  color: var(--muted);
  font-size: 11px;
}

.bank-list {
  display: grid;
  gap: 8px;
}

.sub-edit-list {
  display: grid;
  gap: 12px;
}

.sub-edit {
  display: grid;
  gap: 8px;
  padding: 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface);
}

.sub-edit-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.sub-edit-index {
  flex: 0 0 auto;
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 10px;
}

.sub-mode-fixed {
  color: var(--muted);
  font-size: 11px;
}

@media (max-width: 720px) {
  .editor-top {
    flex-wrap: wrap;
  }
}
</style>
