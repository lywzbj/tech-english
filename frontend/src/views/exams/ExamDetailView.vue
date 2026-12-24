<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowRight, Delete, Edit, EditPen, Plus, Timer, Upload } from '@element-plus/icons-vue'
import { examsApi } from '@/api'
import ConceptNodeSelect from '@/components/concept/ConceptNodeSelect.vue'
import ExamImportDialog from '@/components/exam/ExamImportDialog.vue'
import ExamQuestionDialog from '@/components/exam/ExamQuestionDialog.vue'
import { errorMessage } from '@/utils/error'
import { answerModeLabel, examTypeLabel, groupByExamType, resolveAnswerMode } from '@/utils/exam'
import type {
  ExamPaperDetail,
  ExamPaperRequest,
  ExamTagOption,
} from '@/types/api'

const route = useRoute()
const router = useRouter()
const paperId = computed(() => Number(route.params.id))

const paper = ref<ExamPaperDetail | null>(null)
const loading = ref(true)
const errorText = ref('')

/* ---- 题目按题型聚合，默认收起 ---- */
const expandedTypes = ref<Record<string, boolean>>({})
const questionGroups = computed(() => groupByExamType(paper.value?.questions ?? []))

function toggleGroup(type: string) {
  expandedTypes.value[type] = !expandedTypes.value[type]
}

/* ---- 试卷信息编辑 ---- */
const editOpen = ref(false)
const savingPaper = ref(false)
const editForm = reactive<ExamPaperRequest>({ name: '', tag: '', durationMinutes: 60, conceptNodeId: null })
const tagOptions = ref<ExamTagOption[]>([])

/* ---- 题目新增 / 编辑 ---- */
const questionDialogOpen = ref(false)
const editingQuestionId = ref<number | null>(null)

/* ---- 导入题目 ---- */
const importOpen = ref(false)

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
  editForm.conceptNodeId = paper.value.conceptNodeId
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

function openAddQuestion() {
  editingQuestionId.value = null
  questionDialogOpen.value = true
}

function openEditQuestion(questionId: number) {
  editingQuestionId.value = questionId
  questionDialogOpen.value = true
}

function onQuestionSaved(updated: ExamPaperDetail) {
  paper.value = updated
}

function onImportSaved(updated: ExamPaperDetail) {
  paper.value = updated
}

async function removeQuestion(questionId: number) {
  try {
    paper.value = await examsApi.removeQuestion(paperId.value, questionId)
    ElMessage.success('题目已从试卷移除')
  } catch (err) {
    ElMessage.error(errorMessage(err, '移除失败'))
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
            <span v-if="paper.conceptName" class="pill">概念 · {{ paper.conceptName }}</span>
            <span class="pill amber">{{ paper.questions.length }} 题 · {{ paper.totalScore }} 分</span>
            <span class="pill">限时 {{ paper.durationMinutes }} 分钟</span>
          </div>
          <h1>{{ paper.name }}</h1>
        </div>
        <div class="paper-head-actions">
          <el-button @click="openEdit" :icon="Edit">编辑</el-button>
          <el-button type="primary" plain :icon="Upload" @click="importOpen = true">
            导入题目
          </el-button>
          <el-button
            :icon="EditPen"
            :disabled="!paper.questions.length"
            @click="router.push({ path: `/exams/${paper.id}/practice`, query: { mode: 'practice' } })"
          >
            练习
          </el-button>
          <el-button
            type="primary"
            :icon="Timer"
            :disabled="!paper.questions.length"
            @click="router.push({ path: `/exams/${paper.id}/practice`, query: { mode: 'exam' } })"
          >
            考试
          </el-button>
        </div>
      </header>

      <section class="question-section">
        <div class="section-head">
          <h2 class="section-title">题目（{{ paper.questions.length }}）</h2>
          <el-button size="small" :icon="Plus" @click="openAddQuestion">新增题目</el-button>
        </div>
        <div v-if="!paper.questions.length" class="card empty-pool">
          <p>还没有题目。可以「新增题目」手动录入，或通过 Word / Markdown 导入后由 AI 整理。</p>
        </div>
        <div v-else class="question-groups">
          <section v-for="group in questionGroups" :key="group.type" class="question-group card">
            <button
              type="button"
              class="question-group-head"
              :aria-expanded="Boolean(expandedTypes[group.type])"
              @click="toggleGroup(group.type)"
            >
              <span class="question-group-title">
                {{ group.label }}<span class="question-group-count">（{{ group.items.length }}）</span>
              </span>
              <el-icon
                class="question-group-chevron"
                :class="{ open: expandedTypes[group.type] }"
              >
                <ArrowRight />
              </el-icon>
            </button>
            <div v-show="expandedTypes[group.type]" class="question-group-body">
              <div
                v-for="{ item: question, index } in group.items"
                :key="question.id"
                class="question-row"
              >
                <div class="question-row-main">
                  <span class="q-index">{{ index + 1 }}</span>
                  <div>
                    <p class="q-prompt">{{ question.prompt }}</p>
                    <p v-if="question.material" class="q-material">{{ question.material }}</p>
                    <ul v-if="question.wordBank?.length" class="q-options">
                      <li v-for="entry in question.wordBank" :key="entry">{{ entry }}</li>
                    </ul>
                    <ul v-if="question.options.length" class="q-options">
                      <li v-for="option in question.options" :key="option">{{ option }}</li>
                    </ul>
                    <ul v-if="question.subQuestions?.length" class="q-subs">
                      <li v-for="(sub, subIndex) in question.subQuestions" :key="subIndex">
                        {{ sub.stem || `第 ${subIndex + 1} 小题` }}（{{ answerModeLabel(resolveAnswerMode(question.type, sub.answerMode, sub.options, question.wordBank || [])) }}）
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
                <div class="question-actions">
                  <el-button
                    size="small"
                    text
                    :icon="Edit"
                    title="编辑题目"
                    @click="openEditQuestion(question.id)"
                  />
                  <el-popconfirm title="从试卷移除该题？" width="200" @confirm="removeQuestion(question.id)">
                    <template #reference>
                      <el-button size="small" text type="danger" :icon="Delete" title="移除题目" />
                    </template>
                  </el-popconfirm>
                </div>
              </div>
            </div>
          </section>
        </div>
      </section>

      <section v-if="paper.attempts.length" class="attempts-section">
        <h2 class="section-title">作答历史</h2>
        <el-table :data="paper.attempts" class="attempt-table">
          <el-table-column label="提交时间" min-width="140">
            <template #default="{ row }">{{ row.submittedAt ? new Date(row.submittedAt).toLocaleString() : '—' }}</template>
          </el-table-column>
          <el-table-column label="模式" width="80">
            <template #default="{ row }">
              <span class="pill">{{ row.mode === 'PRACTICE' ? '练习' : '考试' }}</span>
            </template>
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

      <ExamQuestionDialog
        v-model="questionDialogOpen"
        :paper-id="paper.id"
        :question-id="editingQuestionId"
        @saved="onQuestionSaved"
      />
      <ExamImportDialog v-model="importOpen" :paper-id="paper.id" @saved="onImportSaved" />
    </template>

    <el-dialog v-model="editOpen" title="编辑试卷" width="460px">
      <el-form :model="editForm" label-width="96px">
        <el-form-item label="试卷名称">
          <el-input v-model="editForm.name" maxlength="120" />
        </el-form-item>
        <el-form-item label="试卷标签">
          <el-select v-model="editForm.tag" class="full-width">
            <el-option v-for="tag in tagOptions" :key="tag.value" :label="tag.label" :value="tag.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="概念知识点">
          <ConceptNodeSelect v-model="editForm.conceptNodeId" placeholder="选择来源概念知识点（可不选）" />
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

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.section-title {
  font-family: var(--font-reading);
  font-size: 20px;
  font-weight: 600;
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

.question-groups {
  display: grid;
  gap: 12px;
  margin-top: 12px;
}

.question-group {
  overflow: hidden;
}

.question-group-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  padding: 14px 18px;
  border: 0;
  background: transparent;
  color: var(--ink);
  font: inherit;
  text-align: left;
  cursor: pointer;
  transition: background 0.15s ease;
}

.question-group-head:hover {
  background: var(--surface-2);
}

.question-group-head:focus-visible {
  outline: 2px solid var(--green);
  outline-offset: -2px;
}

.question-group-title {
  font-size: 14px;
  font-weight: 600;
}

.question-group-count {
  color: var(--muted);
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 500;
}

.question-group-chevron {
  flex: 0 0 auto;
  color: var(--muted);
  font-size: 14px;
  transition: transform 0.18s ease;
}

.question-group-chevron.open {
  transform: rotate(90deg);
}

.question-group-body {
  border-top: 1px solid var(--line);
}

.question-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
  padding: 16px 18px;
}

.question-row + .question-row {
  border-top: 1px solid var(--line);
}

.question-row-main {
  display: flex;
  gap: 12px;
  min-width: 0;
}

.question-actions {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 2px;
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

  .paper-head-actions {
    flex-wrap: wrap;
  }
}
</style>
