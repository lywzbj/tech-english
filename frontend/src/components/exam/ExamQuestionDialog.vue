<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { examsApi } from '@/api'
import ExamQuestionEditor from '@/components/exam/ExamQuestionEditor.vue'
import { errorMessage } from '@/utils/error'
import type { ExamPaperDetail, ExamQuestionContent } from '@/types/api'

const props = defineProps<{
  modelValue: boolean
  paperId: number
  /** null = add a new question; otherwise edit this saved question in place. */
  questionId: number | null
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  saved: [paper: ExamPaperDetail]
}>()

const dialogVisible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

const item = ref<ExamQuestionContent>(blankQuestion())
const loading = ref(false)
const saving = ref(false)
let loadToken = 0

function blankQuestion(): ExamQuestionContent {
  return {
    type: 'MCQ',
    prompt: '',
    options: ['', '', '', ''],
    answer: '',
    explanation: '',
    score: 2,
    material: '',
    subQuestions: [],
    wordBank: [],
  }
}

function normalizeEditable(value: ExamQuestionContent): ExamQuestionContent {
  return {
    type: value.type,
    prompt: value.prompt ?? '',
    options: [...(value.options ?? [])],
    answer: value.answer ?? '',
    explanation: value.explanation ?? '',
    score: Number(value.score) || 0,
    material: value.material ?? '',
    subQuestions: (value.subQuestions ?? []).map((sub) => ({
      ...sub,
      options: [...(sub.options ?? [])],
    })),
    wordBank: [...(value.wordBank ?? [])],
  }
}

async function prepare() {
  const token = ++loadToken
  loading.value = false
  if (props.questionId == null) {
    item.value = blankQuestion()
    return
  }
  loading.value = true
  item.value = blankQuestion()
  try {
    const data = await examsApi.editableQuestion(props.paperId, props.questionId)
    if (token !== loadToken) return
    item.value = normalizeEditable(data)
  } catch (err) {
    if (token !== loadToken) return
    ElMessage.error(errorMessage(err, '加载题目失败'))
    dialogVisible.value = false
  } finally {
    if (token === loadToken) loading.value = false
  }
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) prepare()
  },
)

async function save() {
  if (saving.value || loading.value) return
  saving.value = true
  try {
    const content: ExamQuestionContent = {
      type: item.value.type,
      prompt: item.value.prompt,
      options: [...item.value.options],
      answer: item.value.answer,
      explanation: item.value.explanation,
      score: item.value.score,
      material: item.value.material ?? '',
      subQuestions: (item.value.subQuestions ?? []).map((sub) => ({
        ...sub,
        options: [...sub.options],
      })),
      wordBank: [...(item.value.wordBank ?? [])],
    }
    let paper: ExamPaperDetail
    if (props.questionId == null) {
      const response = await examsApi.saveQuestions(props.paperId, [
        { ...content, tempId: null, warnings: [] },
      ])
      paper = response.paper
      ElMessage.success('题目已添加')
    } else {
      paper = await examsApi.updateQuestion(props.paperId, props.questionId, content)
      ElMessage.success('题目已更新')
    }
    emit('saved', paper)
    dialogVisible.value = false
  } catch (err) {
    ElMessage.error(errorMessage(err, '保存题目失败，请检查各字段后重试'))
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-dialog
    v-model="dialogVisible"
    :title="questionId == null ? '新增题目' : '编辑题目'"
    width="min(860px, 96vw)"
    top="4vh"
    :close-on-click-modal="false"
  >
    <div v-loading="loading" class="question-dialog-body">
      <p class="dialog-hint">
        {{ questionId == null ? '按题型填写题目内容与答案，保存后即可用于作答。' : '修改会直接作用于这道题；已开始的作答和历史成绩保留作答时的内容。' }}
      </p>
      <ExamQuestionEditor
        v-if="!loading"
        :item="item"
        :type-locked="questionId != null"
      />
    </div>
    <template #footer>
      <el-button @click="dialogVisible = false">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="loading" @click="save">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.question-dialog-body {
  min-height: 120px;
  max-height: 72vh;
  overflow: auto;
  padding-right: 4px;
}

.dialog-hint {
  margin-bottom: 14px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.7;
}
</style>
