<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { MagicStick } from '@element-plus/icons-vue'
import { examsApi } from '@/api'
import ExamQuestionEditor from '@/components/exam/ExamQuestionEditor.vue'
import MarkdownEditor from '@/components/common/MarkdownEditor.vue'
import { errorMessage } from '@/utils/error'
import type { ExamDraftItem, ExamPaperDetail } from '@/types/api'

type Step = 'source' | 'review'
type SourceTab = 'file' | 'markdown'

const props = defineProps<{
  modelValue: boolean
  paperId: number
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  saved: [paper: ExamPaperDetail]
}>()

const dialogVisible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

const step = ref<Step>('source')
const sourceTab = ref<SourceTab>('file')
const fileInput = ref<HTMLInputElement | null>(null)
const selectedFile = ref<File | null>(null)
const markdown = ref('')
const parsing = ref(false)
const saving = ref(false)
const draftItems = ref<ExamDraftItem[]>([])
let parseToken = 0

const draftTotalScore = computed(() =>
  draftItems.value.reduce((sum, item) => sum + (Number(item.score) || 0), 0),
)
const draftWarningCount = computed(() =>
  draftItems.value.filter((item) => item.warnings.length).length,
)
const hasUnsaved = computed(
  () => step.value === 'review' || Boolean(selectedFile.value) || Boolean(markdown.value.trim()),
)

const markdownPlaceholder = `# 第一部分 单项选择

1. She ___ to school every day.
A. go  B. goes  C. went  D. going
答案：B
解析：主语是第三人称单数，一般现在时用 goes。

# 第二部分 阅读理解

阅读短文，选择最佳答案。
（粘贴短文与各小题，答案可统一写在末尾）`

const markdownExample = `## 一、单项选择
1. This is ___ useful book.
A. a  B. an  C. the  D. /
答案：A

## 二、阅读
Passage...
1. What is the passage mainly about?
A. ...  B. ...
答案：B`

function pickFile() {
  fileInput.value?.click()
}

function onFileChange(event: Event) {
  selectedFile.value = (event.target as HTMLInputElement).files?.[0] ?? null
}

function resetFlow() {
  parseToken++
  step.value = 'source'
  sourceTab.value = 'file'
  selectedFile.value = null
  markdown.value = ''
  parsing.value = false
  saving.value = false
  draftItems.value = []
  if (fileInput.value) fileInput.value.value = ''
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) resetFlow()
  },
)

function normalizeDraft(items: ExamDraftItem[]): ExamDraftItem[] {
  return items.map((item) => ({
    ...item,
    options: [...(item.options ?? [])],
    warnings: [...(item.warnings ?? [])],
    material: item.material ?? '',
    subQuestions: (item.subQuestions ?? []).map((sub) => ({
      ...sub,
      options: [...(sub.options ?? [])],
    })),
  }))
}

async function startParse() {
  if (parsing.value) return
  if (sourceTab.value === 'file' && !selectedFile.value) {
    ElMessage.warning('请先选择 Word 或 Markdown 文件')
    return
  }
  if (sourceTab.value === 'markdown' && !markdown.value.trim()) {
    ElMessage.warning('请先填写 Markdown 题目内容')
    return
  }
  const token = ++parseToken
  parsing.value = true
  try {
    const draft = sourceTab.value === 'file'
      ? await examsApi.importFile(props.paperId, selectedFile.value as File)
      : await examsApi.importMarkdown(props.paperId, markdown.value)
    if (token !== parseToken) return
    if (!draft.questions.length) {
      ElMessage.warning('AI 没有从内容中识别出题目，请检查题目是否完整后重试')
      return
    }
    draftItems.value = normalizeDraft(draft.questions)
    step.value = 'review'
    ElMessage.success(`解析出 ${draft.questions.length} 道草稿题，请审核后入库`)
  } catch (err) {
    if (token === parseToken) ElMessage.error(errorMessage(err, '题目解析失败'))
  } finally {
    if (token === parseToken) parsing.value = false
  }
}

async function saveDraft() {
  if (!draftItems.value.length || saving.value) return
  saving.value = true
  try {
    const response = await examsApi.saveQuestions(props.paperId, draftItems.value)
    ElMessage.success(`已导入 ${response.added} 道题目`)
    emit('saved', response.paper)
    dialogVisible.value = false
  } catch (err) {
    ElMessage.error(errorMessage(err, '保存题目失败，请修正标黄项后重试'))
  } finally {
    saving.value = false
  }
}

function discardReview() {
  step.value = 'source'
  draftItems.value = []
}

function beforeClose(done: () => void) {
  if (parsing.value) {
    ElMessage.warning('正在解析题目，请稍候')
    return
  }
  if (saving.value) return
  if (!hasUnsaved.value) {
    done()
    return
  }
  ElMessageBox.confirm('退出后本次填写和未入库的草稿不会保留，确定放弃？', '放弃导入', {
    type: 'warning',
    confirmButtonText: '放弃',
    cancelButtonText: '继续编辑',
  })
    .then(() => done())
    .catch(() => undefined)
}

function close() {
  beforeClose(() => {
    dialogVisible.value = false
  })
}
</script>

<template>
  <el-dialog
    v-model="dialogVisible"
    title="导入题目"
    width="min(980px, 96vw)"
    top="3vh"
    :close-on-click-modal="false"
    :before-close="beforeClose"
  >
    <div v-if="parsing" class="parsing-panel">
      <el-icon class="is-loading" :size="24"><MagicStick /></el-icon>
      <h3>AI 正在解析题目…</h3>
      <p>题目较长时会分段调用模型，可能需要几分钟。解析完成前不会保存任何内容。</p>
    </div>

    <template v-else-if="step === 'source'">
      <p class="source-hint">
        上传文档或直接编写 Markdown，AI 会按现有题型整理成草稿；逐题检查并确认后才会写入试卷。
      </p>
      <el-tabs v-model="sourceTab">
        <el-tab-pane label="上传文件" name="file">
          <div class="source-panel">
            <p class="source-copy">
              支持 Word（.docx）和 Markdown（.md / .markdown）。旧版 .doc 请先另存为 .docx。
            </p>
            <input
              ref="fileInput"
              type="file"
              accept=".docx,.md,.markdown"
              class="hidden-input"
              @change="onFileChange"
            />
            <div class="file-picker">
              <el-button @click="pickFile">选择文件</el-button>
              <span v-if="selectedFile" class="picked-file">{{ selectedFile.name }}</span>
              <span v-else class="picked-empty">尚未选择文件</span>
            </div>
          </div>
        </el-tab-pane>
        <el-tab-pane label="Markdown 编写" name="markdown">
          <div class="source-panel markdown-panel">
            <p class="source-copy">
              不用遵守固定格式：标题、题号、选项、短文和末尾答案区都可以自然书写，AI 负责识别题型。
            </p>
            <MarkdownEditor
              v-model="markdown"
              :maxlength="30_000"
              :placeholder="markdownPlaceholder"
            />
            <details class="example-box">
              <summary>查看示例</summary>
              <pre>{{ markdownExample }}</pre>
            </details>
          </div>
        </el-tab-pane>
      </el-tabs>
    </template>

    <template v-else>
      <div class="draft-head">
        <div>
          <h3>审核 AI 解析的题目（{{ draftItems.length }} 题）</h3>
          <p>
            当前合计 {{ draftTotalScore }} 分
            <span v-if="draftWarningCount" class="warn-text">
              · {{ draftWarningCount }} 题有待修正问题（保存前请处理）
            </span>
          </p>
        </div>
        <el-button text @click="discardReview">返回修改来源</el-button>
      </div>

      <div class="draft-scroll">
        <div
          v-for="(item, i) in draftItems"
          :key="item.tempId ?? i"
          class="draft-item"
          :class="{ warn: item.warnings.length }"
        >
          <ExamQuestionEditor
            :item="item"
            :index="i + 1"
            removable
            :warnings="item.warnings"
            @remove="draftItems.splice(i, 1)"
          />
        </div>
        <p v-if="!draftItems.length" class="empty-drafts">草稿已清空，请返回来源重新解析。</p>
      </div>
    </template>

    <template #footer>
      <template v-if="step === 'source'">
        <el-button @click="close">取消</el-button>
        <el-button type="primary" :disabled="parsing" @click="startParse">AI 解析</el-button>
      </template>
      <template v-else>
        <el-button :disabled="saving" @click="close">放弃草稿</el-button>
        <el-button type="primary" :loading="saving" :disabled="!draftItems.length" @click="saveDraft">
          确认入库
        </el-button>
      </template>
    </template>
  </el-dialog>
</template>

<style scoped>
.source-hint {
  margin: -4px 0 10px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.7;
}

.source-panel {
  display: grid;
  gap: 12px;
  padding: 4px 0 8px;
}

.source-copy {
  color: var(--muted);
  font-size: 12px;
  line-height: 1.7;
}

.file-picker {
  display: flex;
  align-items: center;
  gap: 10px;
}

.hidden-input {
  display: none;
}

.picked-file {
  max-width: 420px;
  overflow: hidden;
  color: var(--ink);
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.picked-empty {
  color: var(--faint);
  font-size: 12px;
}

.markdown-panel :deep(.markdown-editor) {
  min-height: 330px;
}

.markdown-panel :deep(.editor-input),
.markdown-panel :deep(.preview-body) {
  min-height: 280px;
}

.example-box {
  color: var(--muted);
  font-size: 11px;
}

.example-box summary {
  cursor: pointer;
}

.example-box pre {
  margin: 8px 0 0;
  padding: 10px 12px;
  overflow: auto;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--surface-2);
  color: var(--ink);
  font-family: var(--font-mono);
  font-size: 11px;
  line-height: 1.7;
  white-space: pre-wrap;
}

.parsing-panel {
  display: grid;
  justify-items: center;
  gap: 10px;
  padding: 52px 20px;
  text-align: center;
}

.parsing-panel h3 {
  font-family: var(--font-reading);
  font-size: 20px;
}

.parsing-panel p {
  max-width: 520px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.8;
}

.draft-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
}

.draft-head h3 {
  font-family: var(--font-reading);
  font-size: 20px;
  font-weight: 600;
}

.draft-head p {
  margin-top: 5px;
  color: var(--muted);
  font-size: 11px;
}

.warn-text {
  color: var(--amber-text, #b45309);
}

.draft-scroll {
  display: grid;
  gap: 12px;
  max-height: 63vh;
  overflow: auto;
  padding-right: 4px;
}

.draft-item {
  padding: 14px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--surface-2);
}

.draft-item.warn {
  border-color: var(--amber-line, #fcd34d);
}

.empty-drafts {
  padding: 32px;
  color: var(--muted);
  font-size: 12px;
  text-align: center;
}
</style>
