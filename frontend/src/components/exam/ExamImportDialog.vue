<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Document, Download, MagicStick } from '@element-plus/icons-vue'
import { examsApi } from '@/api'
import ExamQuestionEditor from '@/components/exam/ExamQuestionEditor.vue'
import MarkdownEditor from '@/components/common/MarkdownEditor.vue'
import { errorMessage } from '@/utils/error'
import type { ExamDraftItem, ExamExcelImportError, ExamPaperDetail } from '@/types/api'

type Step = 'source' | 'review'
type SourceTab = 'file' | 'markdown' | 'excel'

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
const excelInput = ref<HTMLInputElement | null>(null)
const selectedFile = ref<File | null>(null)
const selectedExcelFile = ref<File | null>(null)
const markdown = ref('')
const parsing = ref(false)
const parsingSource = ref<SourceTab>('file')
const parsedSource = ref<SourceTab>('file')
const templateDownloading = ref(false)
const saving = ref(false)
const draftItems = ref<ExamDraftItem[]>([])
const excelErrors = ref<ExamExcelImportError[]>([])
let parseToken = 0

const draftTotalScore = computed(() =>
  draftItems.value.reduce((sum, item) => sum + (Number(item.score) || 0), 0),
)
const draftWarningCount = computed(() =>
  draftItems.value.filter((item) => item.warnings.length).length,
)
const hasUnsaved = computed(
  () =>
    step.value === 'review' ||
    Boolean(selectedFile.value) ||
    Boolean(selectedExcelFile.value) ||
    Boolean(markdown.value.trim()),
)
const parsingTitle = computed(() =>
  parsingSource.value === 'excel' ? '正在解析 Excel…' : 'AI 正在解析题目…',
)
const parsingHint = computed(() =>
  parsingSource.value === 'excel'
    ? '直接读取表格内容并校验表头、行和单元格，不调用 AI；解析完成前不会保存任何内容。'
    : '题目较长时会分段调用模型，可能需要几分钟。解析完成前不会保存任何内容。',
)
const reviewHeading = computed(() =>
  parsedSource.value === 'excel' ? '审核 Excel 解析的题目' : '审核 AI 解析的题目',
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

function pickExcelFile() {
  excelInput.value?.click()
}

function onExcelChange(event: Event) {
  selectedExcelFile.value = (event.target as HTMLInputElement).files?.[0] ?? null
  excelErrors.value = []
}

function resetFlow() {
  parseToken++
  step.value = 'source'
  sourceTab.value = 'file'
  selectedFile.value = null
  selectedExcelFile.value = null
  markdown.value = ''
  parsing.value = false
  parsingSource.value = 'file'
  parsedSource.value = 'file'
  templateDownloading.value = false
  saving.value = false
  draftItems.value = []
  excelErrors.value = []
  if (fileInput.value) fileInput.value.value = ''
  if (excelInput.value) excelInput.value.value = ''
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
      answerMode: sub.answerMode ?? null,
    })),
    wordBank: [...(item.wordBank ?? [])],
  }))
}

function excelErrorsOf(err: unknown): ExamExcelImportError[] {
  const data = (err as { response?: { data?: { errors?: unknown } } } | null)?.response?.data
  return Array.isArray(data?.errors) ? (data.errors as ExamExcelImportError[]) : []
}

function errorLocation(error: ExamExcelImportError) {
  const row = error.row != null ? `第 ${error.row} 行` : ''
  const column = error.column ? `${error.column} 列` : ''
  const position = [row, column].filter(Boolean).join(' ')
  return position ? `${error.sheet} · ${position}` : error.sheet
}

async function downloadTemplate() {
  if (templateDownloading.value) return
  templateDownloading.value = true
  try {
    const blob = await examsApi.downloadExcelTemplate()
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = '试卷题目导入模板.xlsx'
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (err) {
    ElMessage.error(errorMessage(err, '下载 Excel 模板失败'))
  } finally {
    templateDownloading.value = false
  }
}

async function startParse() {
  if (parsing.value) return
  const source = sourceTab.value
  if (source === 'file' && !selectedFile.value) {
    ElMessage.warning('请先选择 Word 或 Markdown 文件')
    return
  }
  if (source === 'markdown' && !markdown.value.trim()) {
    ElMessage.warning('请先填写 Markdown 题目内容')
    return
  }
  if (source === 'excel' && !selectedExcelFile.value) {
    ElMessage.warning('请先选择 Excel 文件（.xlsx）')
    return
  }
  const token = ++parseToken
  parsingSource.value = source
  parsing.value = true
  if (source === 'excel') excelErrors.value = []
  try {
    const draft = source === 'file'
      ? await examsApi.importFile(props.paperId, selectedFile.value as File)
      : source === 'markdown'
        ? await examsApi.importMarkdown(props.paperId, markdown.value)
        : await examsApi.importExcel(props.paperId, selectedExcelFile.value as File)
    if (token !== parseToken) return
    if (!draft.questions.length) {
      ElMessage.warning(
        source === 'excel'
          ? 'Excel 中没有解析出题目'
          : 'AI 没有从内容中识别出题目，请检查题目是否完整后重试',
      )
      return
    }
    draftItems.value = normalizeDraft(draft.questions)
    parsedSource.value = source
    step.value = 'review'
    ElMessage.success(`解析出 ${draft.questions.length} 道草稿题，请审核后入库`)
  } catch (err) {
    if (token !== parseToken) return
    if (source === 'excel') {
      const errors = excelErrorsOf(err)
      if (errors.length) {
        excelErrors.value = errors
        ElMessage.error(`Excel 中发现 ${errors.length} 处问题，请按提示修正后重新上传`)
        return
      }
    }
    ElMessage.error(errorMessage(err, source === 'excel' ? 'Excel 解析失败' : '题目解析失败'))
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
      <el-icon v-if="parsingSource === 'excel'" :size="24"><Document /></el-icon>
      <el-icon v-else class="is-loading" :size="24"><MagicStick /></el-icon>
      <h3>{{ parsingTitle }}</h3>
      <p>{{ parsingHint }}</p>
    </div>

    <template v-else-if="step === 'source'">
      <p class="source-hint">
        上传文档或直接编写 Markdown 时由 AI 整理成草稿；也可下载 Excel 模板直接填写导入，不调用 AI。逐题检查并确认后才会写入试卷。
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
        <el-tab-pane label="Excel 导入" name="excel">
          <div class="source-panel excel-panel">
            <p class="source-copy">
              无需调用 AI：下载模板并在「题目」「小题」工作表中按表头填写后上传 .xlsx 文件。表头必须与模板一致；任一行或单元格有误会一次性列出全部问题。
            </p>
            <input
              ref="excelInput"
              type="file"
              accept=".xlsx"
              class="hidden-input"
              @change="onExcelChange"
            />
            <div class="file-picker">
              <el-button :icon="Download" :loading="templateDownloading" @click="downloadTemplate">
                下载 Excel 模板
              </el-button>
              <el-button type="primary" plain @click="pickExcelFile">选择 Excel 文件</el-button>
              <span v-if="selectedExcelFile" class="picked-file">{{ selectedExcelFile.name }}</span>
              <span v-else class="picked-empty">尚未选择文件</span>
            </div>
            <ul class="excel-tips">
              <li>支持 .xlsx；题型可填 MCQ、TRUE_FALSE、FILL_BLANK、WRITING、CLOZE、READING、DIALOGUE（补全对话）、WORD_FORM（方框选词）或对应中文名。</li>
              <li>复合题在「题目」表填写材料和题干；补全对话、方框选词在「词框」列填写共享句子或单词，在「小题」表按大题号填写各小题。</li>
              <li>「小题」表的「作答方式」可填 CHOICE（用小题选项）、BANK_CHOICE（选词框）、FILL（填词/短语）或 OPEN（写完整句子，AI 判分）；留空时按题型自动推断。</li>
              <li>模板中的「填写说明」工作表列出了每一列的填写规则和示例。</li>
            </ul>
            <div v-if="excelErrors.length" class="excel-errors">
              <div class="excel-errors-head">
                <strong>Excel 解析发现 {{ excelErrors.length }} 处问题</strong>
                <span>请修正后重新上传</span>
              </div>
              <ul class="excel-error-list">
                <li
                  v-for="(error, index) in excelErrors"
                  :key="`${error.sheet}-${error.row}-${error.column}-${index}`"
                >
                  <span class="excel-error-loc">{{ errorLocation(error) }}</span>
                  <span>{{ error.message }}</span>
                </li>
              </ul>
            </div>
          </div>
        </el-tab-pane>
      </el-tabs>
    </template>

    <template v-else>
      <div class="draft-head">
        <div>
          <h3>{{ reviewHeading }}（{{ draftItems.length }} 题）</h3>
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
        <el-button type="primary" :disabled="parsing" @click="startParse">
          {{ sourceTab === 'excel' ? '解析 Excel' : 'AI 解析' }}
        </el-button>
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

.excel-panel {
  gap: 14px;
}

.excel-tips {
  margin: 0;
  padding-left: 18px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.8;
}

.excel-errors {
  border: 1px solid var(--rose-line);
  border-radius: 10px;
  background: var(--rose-soft);
  color: var(--rose);
  padding: 12px 14px;
}

.excel-errors-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
  font-size: 12px;
}

.excel-errors-head span {
  color: var(--muted);
  font-size: 11px;
}

.excel-error-list {
  display: grid;
  gap: 6px;
  max-height: 220px;
  margin: 0;
  padding: 0;
  overflow: auto;
  list-style: none;
  font-size: 12px;
  line-height: 1.6;
}

.excel-error-list li {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.excel-error-loc {
  flex: 0 0 auto;
  padding: 0 6px;
  border-radius: 5px;
  background: rgba(255, 255, 255, 0.35);
  font-family: var(--font-mono);
  font-size: 10px;
  white-space: nowrap;
}

.file-picker {
  display: flex;
  flex-wrap: wrap;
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
