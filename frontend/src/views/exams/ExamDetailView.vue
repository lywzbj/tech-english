<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Delete, Edit, Document, MagicStick } from '@element-plus/icons-vue'
import { examsApi } from '@/api'
import { errorMessage } from '@/utils/error'
import { examTypeLabel, isCompositeType } from '@/utils/exam'
import type {
  ExamDraftItem,
  ExamPaperDetail,
  ExamPaperRequest,
  ExamSubQuestionDraft,
  ExamTagOption,
} from '@/types/api'

type ImportPhase = 'idle' | 'uploading' | 'review'

const route = useRoute()
const router = useRouter()
const paperId = computed(() => Number(route.params.id))

const paper = ref<ExamPaperDetail | null>(null)
const loading = ref(true)
const errorText = ref('')

/* ---- 试卷信息编辑 ---- */
const editOpen = ref(false)
const savingPaper = ref(false)
const editForm = reactive<ExamPaperRequest>({ name: '', tag: '', durationMinutes: 60 })
const tagOptions = ref<ExamTagOption[]>([])

/* ---- Word 导入 ---- */
const importPhase = ref<ImportPhase>('idle')
const fileInput = ref<HTMLInputElement | null>(null)
const selectedFile = ref<File | null>(null)
/** 已点「开始解析」、请求进行中；与「已选文件」分开，选完文件仍可停留在确认步骤 */
const parsing = ref(false)
const draftItems = ref<ExamDraftItem[]>([])
const savingDraft = ref(false)
const parseHint = ref('AI 会按分段调用模型抽取题目，可能需要几分钟，请稍候…')

const draftTotalScore = computed(() =>
  draftItems.value.reduce((sum, item) => sum + (Number(item.score) || 0), 0),
)
const draftWarningCount = computed(() =>
  draftItems.value.filter((item) => item.warnings.length).length,
)

const typeOptions = [
  { value: 'MCQ', label: '单选题' },
  { value: 'TRUE_FALSE', label: '判断题' },
  { value: 'FILL_BLANK', label: '填空题' },
  { value: 'WRITING', label: '写作题' },
  { value: 'CLOZE', label: '完形填空' },
  { value: 'READING', label: '阅读理解' },
]

/* ---- 复合题(完形/阅读)草稿编辑 ---- */

function newSubQuestion(): ExamSubQuestionDraft {
  return { stem: '', options: [], answer: '', explanation: '', score: 1 }
}

function subsOf(item: ExamDraftItem): ExamSubQuestionDraft[] {
  if (!item.subQuestions) item.subQuestions = []
  return item.subQuestions
}

/** 小节总分 = Σ小题分;服务端保存时同样以此重算。 */
function compositeSubtotal(item: ExamDraftItem): number {
  return subsOf(item).reduce((sum, sub) => sum + (Number(sub.score) || 0), 0)
}

function syncCompositeScore(item: ExamDraftItem) {
  if (isCompositeType(item.type)) item.score = compositeSubtotal(item)
}

function addSubQuestion(item: ExamDraftItem) {
  subsOf(item).push(newSubQuestion())
  syncCompositeScore(item)
}

function removeSubQuestion(item: ExamDraftItem, index: number) {
  subsOf(item).splice(index, 1)
  syncCompositeScore(item)
}

function makeSubChoice(item: ExamDraftItem, index: number) {
  const sub = subsOf(item)[index]
  sub.options = ['', '', '', '']
  sub.answer = ''
}

function makeSubBlank(item: ExamDraftItem, index: number) {
  const sub = subsOf(item)[index]
  sub.options = []
  sub.answer = ''
}

function addSubOption(item: ExamDraftItem, index: number) {
  subsOf(item)[index].options.push('')
}

function removeSubOption(item: ExamDraftItem, index: number, optionIndex: number) {
  const sub = subsOf(item)[index]
  const [removed] = sub.options.splice(optionIndex, 1)
  if (removed && sub.answer === removed) sub.answer = ''
}

async function load() {
  loading.value = true
  errorText.value = ''
  try {
    paper.value = await examsApi.detail(paperId.value)
  } catch (err) {
    errorText.value = errorMessage(err, '加载试卷失败')
    paper.value = null
  } finally {
    loading.value = false
  }
}

async function loadTags() {
  try {
    tagOptions.value = await examsApi.tags()
  } catch {
    tagOptions.value = []
  }
}

function openEdit() {
  if (!paper.value) return
  editForm.name = paper.value.name
  editForm.tag = paper.value.tag
  editForm.durationMinutes = paper.value.durationMinutes
  editOpen.value = true
}

async function savePaper() {
  savingPaper.value = true
  try {
    await examsApi.update(paperId.value, { ...editForm })
    editOpen.value = false
    ElMessage.success('试卷信息已更新')
    await load()
  } catch (err) {
    ElMessage.error(errorMessage(err, '保存失败'))
  } finally {
    savingPaper.value = false
  }
}

async function removeQuestion(questionId: number) {
  try {
    paper.value = await examsApi.removeQuestion(paperId.value, questionId)
    ElMessage.success('题目已从试卷移除')
  } catch (err) {
    ElMessage.error(errorMessage(err, '移除失败'))
  }
}

/* ---- 导入流程 ---- */
function pickFile() {
  fileInput.value?.click()
}

function onFileChange(event: Event) {
  const file = (event.target as HTMLInputElement).files?.[0] ?? null
  selectedFile.value = file
}

async function startImport() {
  if (!selectedFile.value) {
    ElMessage.warning('请先选择 .docx 试卷文件')
    return
  }
  parsing.value = true
  try {
    const draft = await examsApi.importDocx(paperId.value, selectedFile.value)
    if (!draft.questions.length) {
      resetImport()
      ElMessage.warning('AI 没有从这份文档中识别出题目，请检查 Word 内容')
      return
    }
    draftItems.value = draft.questions.map((item) => ({
      ...item,
      warnings: [...item.warnings],
      material: item.material ?? '',
      subQuestions: item.subQuestions?.map((sub) => ({ ...sub, options: [...(sub.options ?? [])] })),
    }))
    importPhase.value = 'review'
    ElMessage.success(`解析出 ${draft.questions.length} 道草稿题，请审核后入库`)
  } catch (err) {
    resetImport()
    ElMessage.error(errorMessage(err, '试卷解析失败'))
  } finally {
    parsing.value = false
    selectedFile.value = null
    if (fileInput.value) fileInput.value.value = ''
  }
}

function resetImport() {
  importPhase.value = 'idle'
  parsing.value = false
  selectedFile.value = null
  if (fileInput.value) fileInput.value.value = ''
}

function onDraftTypeChange(item: ExamDraftItem) {
  if (item.type === 'MCQ' && item.options.length < 2) {
    item.options = ['', '', '', '']
  }
  if (item.type === 'TRUE_FALSE') {
    item.options = ['TRUE', 'FALSE']
    if (!['TRUE', 'FALSE'].includes(item.answer)) item.answer = 'TRUE'
  }
  if (item.type === 'FILL_BLANK' || item.type === 'WRITING') {
    item.options = []
  }
  if (isCompositeType(item.type)) {
    item.options = []
    item.answer = ''
    if (item.material == null) item.material = ''
    if (!item.subQuestions?.length) item.subQuestions = [newSubQuestion()]
    syncCompositeScore(item)
  }
  item.warnings = []
}

function addOption(item: ExamDraftItem) {
  item.options.push('')
}

function removeOption(item: ExamDraftItem, index: number) {
  const [removed] = item.options.splice(index, 1)
  if (removed && item.answer === removed) item.answer = ''
}

function discardImport() {
  importPhase.value = 'idle'
  draftItems.value = []
}

async function saveDraft() {
  if (!draftItems.value.length) return
  savingDraft.value = true
  try {
    const response = await examsApi.saveQuestions(paperId.value, draftItems.value)
    paper.value = response.paper
    importPhase.value = 'idle'
    draftItems.value = []
    ElMessage.success(`已导入 ${response.added} 道题目`)
  } catch (err) {
    ElMessage.error(errorMessage(err, '保存题目失败，请修正标黄项后重试'))
  } finally {
    savingDraft.value = false
  }
}

onMounted(() => {
  load()
  loadTags()
})
</script>

<template>
  <div class="page exam-detail-page">
    <div class="detail-topbar">
      <button type="button" class="back-link" @click="router.push('/exams')">← 返回试卷列表</button>
    </div>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="8" />
    </div>
    <div v-else-if="errorText" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ errorText }}</strong>
      <el-button @click="load">重试</el-button>
    </div>

    <template v-else-if="paper">
      <header class="paper-head card">
        <div class="paper-head-main">
          <div class="paper-tags">
            <span class="pill green">{{ paper.tagLabel }}</span>
            <span class="pill amber">{{ paper.questions.length }} 题 · {{ paper.totalScore }} 分</span>
            <span class="pill">限时 {{ paper.durationMinutes }} 分钟</span>
          </div>
          <h1>{{ paper.name }}</h1>
        </div>
        <div class="paper-head-actions">
          <el-button @click="openEdit" :icon="Edit">编辑</el-button>
          <el-button
            v-if="importPhase === 'idle'"
            type="primary"
            plain
            :icon="Document"
            @click="importPhase = 'uploading'; selectedFile = null"
          >
            导入 Word 试卷
          </el-button>
          <el-button
            type="primary"
            :icon="MagicStick"
            :disabled="!paper.questions.length"
            @click="router.push(`/exams/${paper.id}/practice`)"
          >
            开始做题
          </el-button>
        </div>
      </header>

      <!-- 导入：第一步，选择文件 -->
      <section v-if="importPhase === 'uploading' && !draftItems.length" class="card import-card">
        <template v-if="!parsing">
          <h2>上传 Word 试卷（.docx）</h2>
          <p class="import-sub">
            系统读取全文后交由 AI 抽取题目、归一题型并生成草稿，你在下一步逐题审核、设定分值后才会入库。
            旧版 .doc 请先用 Word 另存为 .docx。
          </p>
          <div class="import-actions">
            <input ref="fileInput" type="file" accept=".docx" class="hidden-input" @change="onFileChange" />
            <el-button @click="pickFile">选择文件</el-button>
            <span v-if="selectedFile" class="picked-file">{{ selectedFile.name }}</span>
            <el-button type="primary" :disabled="!selectedFile" @click="startImport">开始解析</el-button>
            <el-button text @click="resetImport">取消</el-button>
          </div>
        </template>
        <template v-else>
          <h2>{{ selectedFile?.name }}</h2>
          <div class="parsing">
            <el-icon class="is-loading" :size="20"><MagicStick /></el-icon>
            <p>{{ parseHint }}</p>
          </div>
          <el-button text type="danger" @click="resetImport">中止</el-button>
        </template>
      </section>

      <!-- 导入：第二步，逐题审核 -->
      <section v-if="importPhase === 'review'" class="card draft-card">
        <div class="draft-head">
          <div>
            <h2>审核 AI 解析的题目（{{ draftItems.length }} 题）</h2>
            <p>
              当前合计 {{ draftTotalScore }} 分
              <span v-if="draftWarningCount" class="warn-text">
                · {{ draftWarningCount }} 题存在待修正问题（保存时会被拦截）
              </span>
            </p>
          </div>
          <div class="draft-head-actions">
            <el-button @click="discardImport">放弃草稿</el-button>
            <el-button type="primary" :loading="savingDraft" @click="saveDraft">确认入库</el-button>
          </div>
        </div>

        <div v-for="(item, i) in draftItems" :key="item.tempId ?? i" class="draft-item" :class="{ warn: item.warnings.length }">
          <div class="draft-item-top">
            <span class="q-index">{{ i + 1 }}</span>
            <el-select v-model="item.type" class="type-select" @change="onDraftTypeChange(item)">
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
            <el-button class="draft-remove" text type="danger" :icon="Delete" @click="draftItems.splice(i, 1)" />
          </div>

          <el-input v-model="item.prompt" type="textarea" :autosize="{ minRows: 2, maxRows: 8 }" placeholder="题干" />

          <!-- 复合题:共享材料 + 逐小题编辑,小节总分 = Σ小题分 -->
          <template v-if="isCompositeType(item.type)">
            <el-input
              v-model="item.material"
              type="textarea"
              :autosize="{ minRows: 4, maxRows: 16 }"
              placeholder="共享材料（完形短文 / 阅读文章原文）"
            />
            <div class="sub-edit-list">
              <div v-for="(sub, subIndex) in item.subQuestions || []" :key="subIndex" class="sub-edit">
                <div class="sub-edit-head">
                  <span class="sub-edit-index">小题 {{ subIndex + 1 }}</span>
                  <el-input v-model="sub.stem" placeholder="小题干（完形可只填题号，如 41）" />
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
                <template v-if="sub.options.length">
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
                  <div class="sub-edit-actions">
                    <el-button size="small" plain @click="addSubOption(item, subIndex)">+ 添加选项</el-button>
                    <el-button size="small" text @click="makeSubBlank(item, subIndex)">改为填空</el-button>
                  </div>
                  <el-select v-model="sub.answer" placeholder="选择正确答案" class="full-width answer-select">
                    <el-option
                      v-for="option in sub.options.filter((o) => o.trim())"
                      :key="option"
                      :label="option"
                      :value="option"
                    />
                  </el-select>
                </template>
                <template v-else>
                  <el-input v-model="sub.answer" placeholder="填空答案；多个可接受答案用 ~ 分隔，如 arrived~had arrived" />
                  <div class="sub-edit-actions">
                    <el-button size="small" plain @click="makeSubChoice(item, subIndex)">改为选择</el-button>
                  </div>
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
              <el-button text type="danger" :icon="Delete" :disabled="item.options.length <= 2" @click="removeOption(item, index)" />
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

          <ul v-if="item.warnings.length" class="warn-list">
            <li v-for="warning in item.warnings" :key="warning">{{ warning }}</li>
          </ul>
        </div>
      </section>

      <!-- 题目列表 -->
      <section v-if="importPhase === 'idle'" class="question-section">
        <h2 class="section-title">题目（{{ paper.questions.length }}）</h2>
        <div v-if="!paper.questions.length" class="card empty-pool">
          <p>还没有题目。点击「导入 Word 试卷」，AI 会自动抽取题目供你审核。</p>
        </div>
        <div v-else class="question-list">
          <div v-for="(question, i) in paper.questions" :key="question.id" class="question-row card">
            <div class="question-row-main">
              <span class="q-index">{{ i + 1 }}</span>
              <div>
                <p class="q-prompt">{{ question.prompt }}</p>
                <p v-if="question.material" class="q-material">{{ question.material }}</p>
                <ul v-if="question.options.length" class="q-options">
                  <li v-for="option in question.options" :key="option">{{ option }}</li>
                </ul>
                <ul v-if="question.subQuestions?.length" class="q-subs">
                  <li v-for="(sub, subIndex) in question.subQuestions" :key="subIndex">
                    {{ sub.stem || `第 ${subIndex + 1} 小题` }}{{ sub.options.length ? `（${sub.options.length} 个选项）` : '（填空）' }}
                  </li>
                </ul>
                <div class="q-meta">
                  <span class="pill">{{ examTypeLabel(question.type) }}</span>
                  <span class="pill green">{{ question.score }} 分</span>
                  <span v-if="question.subQuestions?.length" class="pill amber">
                    {{ question.subQuestions.length }} 个小题
                  </span>
                </div>
              </div>
            </div>
            <el-popconfirm title="从试卷移除该题？" width="200" @confirm="removeQuestion(question.id)">
              <template #reference>
                <el-button size="small" text type="danger" :icon="Delete" />
              </template>
            </el-popconfirm>
          </div>
        </div>
      </section>

      <!-- 作答历史 -->
      <section v-if="importPhase === 'idle' && paper.attempts.length" class="attempts-section">
        <h2 class="section-title">作答历史</h2>
        <el-table :data="paper.attempts" class="attempt-table">
          <el-table-column label="提交时间" min-width="140">
            <template #default="{ row }">{{ row.submittedAt ? new Date(row.submittedAt).toLocaleString() : '进行中' }}</template>
          </el-table-column>
          <el-table-column label="得分" width="140">
            <template #default="{ row }">
              <span v-if="row.status === 'SUBMITTED'" class="attempt-score">{{ row.score }} / {{ row.totalScore }}</span>
              <span v-else class="muted-text">未提交</span>
            </template>
          </el-table-column>
          <el-table-column label="超时" width="80">
            <template #default="{ row }">
              <span v-if="row.overtime" class="overtime-chip">超时</span>
              <span v-else class="muted-text">—</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="110" align="right">
            <template #default="{ row }">
              <el-button
                v-if="row.status === 'SUBMITTED'"
                size="small"
                plain
                @click="router.push(`/exams/attempts/${row.id}`)"
              >
                查看成绩
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </section>
    </template>

    <el-dialog v-model="editOpen" title="编辑试卷" width="460px">
      <el-form :model="editForm" label-width="88px">
        <el-form-item label="试卷名称">
          <el-input v-model="editForm.name" maxlength="120" />
        </el-form-item>
        <el-form-item label="试卷标签">
          <el-select v-model="editForm.tag" class="full-width">
            <el-option v-for="tag in tagOptions" :key="tag.value" :label="tag.label" :value="tag.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="做题时间">
          <el-input-number v-model="editForm.durationMinutes" :min="1" :max="480" :step="5" />
          <span class="unit">分钟</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editOpen = false">取消</el-button>
        <el-button type="primary" :loading="savingPaper" @click="savePaper">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.exam-detail-page {
  max-width: 920px;
  margin: 0 auto;
}

.detail-topbar {
  margin-bottom: 14px;
}

.back-link {
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--muted);
  font-size: 11px;
  cursor: pointer;
}

.back-link:hover {
  color: var(--green);
}

.paper-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  padding: 22px 24px;
}

.paper-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin-bottom: 10px;
}

.paper-head h1 {
  font-family: var(--font-reading);
  font-size: clamp(24px, 3vw, 32px);
  font-weight: 500;
  letter-spacing: -0.03em;
}

.paper-head-actions {
  display: flex;
  flex: 0 0 auto;
  gap: 8px;
}

.import-card,
.draft-card {
  margin-top: 16px;
  padding: 22px 24px;
}

.import-card h2,
.draft-head h2,
.section-title {
  font-family: var(--font-reading);
  font-size: 20px;
  font-weight: 600;
}

.import-sub {
  margin-top: 8px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.7;
}

.import-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 16px;
}

.hidden-input {
  display: none;
}

.picked-file {
  max-width: 260px;
  overflow: hidden;
  color: var(--muted);
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.parsing {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 16px;
  color: var(--muted);
  font-size: 12px;
}

.draft-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.draft-head p {
  margin-top: 6px;
  color: var(--muted);
  font-size: 11px;
}

.draft-head-actions {
  display: flex;
  gap: 8px;
}

.warn-text {
  color: var(--amber-text, #b45309);
}

.draft-item {
  display: grid;
  gap: 10px;
  margin-top: 14px;
  padding: 16px;
  border: 1px solid var(--line);
  border-radius: 12px;
  background: var(--surface-2);
}

.draft-item.warn {
  border-color: var(--amber-line, #fcd34d);
}

.draft-item-top {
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

.draft-remove {
  margin-left: auto;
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

.sub-edit-actions {
  display: flex;
  gap: 8px;
}

.q-material {
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
  margin: 8px 0 0;
  padding: 8px 12px;
  border-left: 3px solid var(--line);
  background: var(--surface-2);
  color: var(--muted);
  font-family: var(--font-reading);
  font-size: 12px;
  line-height: 1.7;
  white-space: pre-wrap;
}

.q-subs {
  margin: 8px 0 0;
  padding: 0 0 0 18px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.8;
}

.unit {
  color: var(--muted);
  font-size: 11px;
}

.question-section,
.attempts-section {
  margin-top: 26px;
}

.question-list {
  display: grid;
  gap: 12px;
  margin-top: 12px;
}

.question-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
  padding: 16px 18px;
}

.question-row-main {
  display: flex;
  gap: 12px;
  min-width: 0;
}

.q-prompt {
  font-size: 13px;
  line-height: 1.65;
  white-space: pre-wrap;
}

.q-options {
  margin: 8px 0 0;
  padding: 0 0 0 18px;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.8;
}

.q-meta {
  display: flex;
  gap: 6px;
  margin-top: 8px;
}

.empty-pool {
  margin-top: 12px;
  padding: 24px;
  color: var(--muted);
  font-size: 12px;
  text-align: center;
}

.attempt-table {
  margin-top: 12px;
  border: 1px solid var(--line);
  border-radius: var(--radius);
  overflow: hidden;
}

.attempt-score {
  font-weight: 600;
  color: var(--green);
  font-size: 12px;
}

.overtime-chip {
  padding: 1px 7px;
  border-radius: 7px;
  background: var(--rose-soft);
  color: var(--rose);
  font-size: 10px;
}

.muted-text {
  color: var(--faint);
  font-size: 11px;
}

@media (max-width: 720px) {
  .paper-head {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
