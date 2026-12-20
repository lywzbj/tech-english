<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { TableInstance } from 'element-plus'
import { Delete, Plus, Tickets } from '@element-plus/icons-vue'
import { examsApi } from '@/api'
import ConceptNodeSelect from '@/components/concept/ConceptNodeSelect.vue'
import { errorMessage } from '@/utils/error'
import type { ExamPaperRequest, ExamPaperSummary, ExamTagOption } from '@/types/api'

const router = useRouter()
const papers = ref<ExamPaperSummary[]>([])
const tagOptions = ref<ExamTagOption[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(10)
const loading = ref(true)
const deleting = ref(false)
const selectedIds = ref<number[]>([])
const tableRef = ref<TableInstance>()
const dialogOpen = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref()
const form = reactive<ExamPaperRequest>({ name: '', tag: '', durationMinutes: 60, conceptNodeId: null })

const formRules = {
  name: [{ required: true, message: '请输入试卷名称', trigger: 'blur' }],
  tag: [{ required: true, message: '请选择试卷标签', trigger: 'change' }],
  durationMinutes: [{ required: true, message: '请设置做题时间', trigger: 'blur' }],
}

const dialogTitle = computed(() => (editingId.value == null ? '新建试卷' : '编辑试卷'))
let loadToken = 0

async function loadTags() {
  try {
    const tags = await examsApi.tags()
    tagOptions.value = tags
    if (!form.tag && tags.length) form.tag = tags[0].value
  } catch (err) {
    ElMessage.error(errorMessage(err, '加载试卷标签失败'))
  }
}

async function loadPapers() {
  const token = ++loadToken
  loading.value = true
  const requestedPage = page.value
  try {
    let result = await examsApi.list({ page: requestedPage - 1, size: pageSize.value })
    if (token !== loadToken) return
    const maxPage = Math.max(1, Math.ceil(result.total / pageSize.value))
    if (requestedPage > maxPage) {
      page.value = maxPage
      result = await examsApi.list({ page: maxPage - 1, size: pageSize.value })
      if (token !== loadToken) return
    }
    papers.value = result.items
    total.value = result.total
    selectedIds.value = []
    tableRef.value?.clearSelection()
  } catch (err) {
    if (token !== loadToken) return
    ElMessage.error(errorMessage(err, '加载试卷列表失败'))
  } finally {
    if (token === loadToken) loading.value = false
  }
}

function changePage(next: number) {
  if (next === page.value) return
  page.value = next
  void loadPapers()
}

function changePageSize(size: number) {
  if (size === pageSize.value) return
  pageSize.value = size
  page.value = 1
  void loadPapers()
}

function onSelectionChange(rows: ExamPaperSummary[]) {
  selectedIds.value = rows.map((row) => row.id)
}

function handleRowClick(row: ExamPaperSummary, column: { type?: string }) {
  if (column?.type === 'selection') return
  openDetail(row)
}

function openCreate() {
  editingId.value = null
  form.name = ''
  form.tag = tagOptions.value[0]?.value ?? ''
  form.durationMinutes = 60
  form.conceptNodeId = null
  dialogOpen.value = true
}

function openEdit(paper: ExamPaperSummary) {
  editingId.value = paper.id
  form.name = paper.name
  form.tag = paper.tag
  form.durationMinutes = paper.durationMinutes
  form.conceptNodeId = paper.conceptNodeId
  dialogOpen.value = true
}

async function submitForm() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (editingId.value == null) {
      await examsApi.create({ ...form })
      ElMessage.success('试卷已创建，去详情页导入或新增题目')
      page.value = 1
    } else {
      await examsApi.update(editingId.value, { ...form })
      ElMessage.success('试卷已更新')
    }
    dialogOpen.value = false
    await loadPapers()
  } catch (err) {
    ElMessage.error(errorMessage(err, '保存失败'))
  } finally {
    saving.value = false
  }
}

function openDetail(row: ExamPaperSummary) {
  router.push(`/exams/${row.id}`)
}

async function removePaper(paper: ExamPaperSummary) {
  try {
    await examsApi.remove(paper.id)
    ElMessage.success('试卷已删除')
    await loadPapers()
  } catch (err) {
    ElMessage.error(errorMessage(err, '删除失败'))
  }
}

async function removeSelected() {
  const ids = [...selectedIds.value]
  if (!ids.length) return
  try {
    await ElMessageBox.confirm(`确定删除选中的 ${ids.length} 份试卷及其题目吗？`, '批量删除', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  deleting.value = true
  try {
    const result = await examsApi.removeMany(ids)
    ElMessage.success(result.deleted > 0 ? `已删除 ${result.deleted} 份试卷` : '所选试卷已不存在')
    await loadPapers()
  } catch (err) {
    ElMessage.error(errorMessage(err, '批量删除失败'))
  } finally {
    deleting.value = false
  }
}

onMounted(() => {
  void loadTags()
  void loadPapers()
})
</script>

<template>
  <div class="page exam-list-page">
    <header class="list-head">
      <div>
        <p class="eyebrow">EXAM PAPERS</p>
        <h1>试卷</h1>
        <p>导入 Word / Markdown / Excel 或手动录题 → 草稿审核 → 练习（不限时、自动保存进度）或考试（限时、交卷判分）。</p>
      </div>
      <div class="head-actions">
        <el-button
          type="danger"
          plain
          :icon="Delete"
          :disabled="selectedIds.length === 0"
          :loading="deleting"
          @click="removeSelected"
        >
          批量删除{{ selectedIds.length ? `（${selectedIds.length}）` : '' }}
        </el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">新建试卷</el-button>
      </div>
    </header>

    <div v-if="loading && !papers.length" class="card card-pad">
      <el-skeleton animated :rows="6" />
    </div>

    <div v-else-if="!papers.length" class="empty">
      <span class="empty-icon"><el-icon><Tickets /></el-icon></span>
      <strong>还没有试卷</strong>
      <p>先新建一张试卷，再到详情页上传 Word（.docx）抽取题目。</p>
      <el-button type="primary" @click="openCreate">新建试卷</el-button>
    </div>

    <template v-else>
      <el-table
        ref="tableRef"
        v-loading="loading"
        :data="papers"
        row-key="id"
        class="paper-table"
        @row-click="handleRowClick"
        @selection-change="onSelectionChange"
      >
        <el-table-column type="selection" width="46" />
        <el-table-column prop="name" label="试卷名称" min-width="220">
          <template #default="{ row }">
            <span class="paper-name">{{ row.name }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="tagLabel" label="标签" width="110">
          <template #default="{ row }">
            <span class="pill">{{ row.tagLabel }}</span>
          </template>
        </el-table-column>
        <el-table-column label="概念知识" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.conceptName">{{ row.conceptName }}</span>
            <span v-else-if="row.conceptNodeId" class="muted-text">知识点已删除</span>
            <span v-else class="muted-text">—</span>
          </template>
        </el-table-column>
        <el-table-column label="题量 / 总分" width="130">
          <template #default="{ row }">{{ row.questionCount }} 题 · {{ row.totalScore }} 分</template>
        </el-table-column>
        <el-table-column label="时长" width="90">
          <template #default="{ row }">{{ row.durationMinutes }} 分钟</template>
        </el-table-column>
        <el-table-column label="做题记录" width="140">
          <template #default="{ row }">
            <span v-if="row.attemptCount">{{ row.attemptCount }} 次</span>
            <span v-if="row.bestScore != null" class="best-score">最佳 {{ row.bestScore }} 分</span>
            <span v-if="!row.attemptCount" class="muted-text">未做过</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="270" align="right">
          <template #default="{ row }">
            <template v-if="row.questionCount">
              <el-button
                size="small"
                @click.stop="router.push({ path: `/exams/${row.id}/practice`, query: { mode: 'practice' } })"
              >
                练习
              </el-button>
              <el-button
                size="small"
                type="primary"
                plain
                @click.stop="router.push({ path: `/exams/${row.id}/practice`, query: { mode: 'exam' } })"
              >
                考试
              </el-button>
            </template>
            <el-button size="small" @click.stop="openEdit(row)">编辑</el-button>
            <el-popconfirm title="删除该试卷及其题目？" width="220" @confirm="removePaper(row)">
              <template #reference>
                <el-button size="small" text type="danger" @click.stop>删除</el-button>
              </template>
            </el-popconfirm>
          </template>
        </el-table-column>
      </el-table>

      <div v-if="total > 0" class="pager">
        <el-pagination
          background
          layout="total, sizes, prev, pager, next, jumper"
          :current-page="page"
          :page-size="pageSize"
          :page-sizes="[10, 20, 50]"
          :total="total"
          @current-change="changePage"
          @size-change="changePageSize"
        />
      </div>
    </template>

    <el-dialog v-model="dialogOpen" :title="dialogTitle" width="460px">
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px">
        <el-form-item label="试卷名称" prop="name">
          <el-input v-model="form.name" maxlength="120" placeholder="如：Unit 5 阶段测试" />
        </el-form-item>
        <el-form-item label="试卷标签" prop="tag">
          <el-select v-model="form.tag" placeholder="选择题型标签" class="full-width">
            <el-option v-for="tag in tagOptions" :key="tag.value" :label="tag.label" :value="tag.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="概念知识点" prop="conceptNodeId">
          <ConceptNodeSelect v-model="form.conceptNodeId" placeholder="选择来源概念知识点（可不选）" />
        </el-form-item>
        <el-form-item label="做题时间" prop="durationMinutes">
          <el-input-number v-model="form.durationMinutes" :min="1" :max="480" :step="5" />
          <span class="unit">分钟</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitForm">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.list-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 20px;
}

.list-head h1 {
  font-family: var(--font-reading);
  font-size: clamp(24px, 3vw, 32px);
  font-weight: 500;
  letter-spacing: -0.03em;
}

.list-head p:not(.eyebrow) {
  max-width: 560px;
  margin-top: 6px;
  color: var(--muted);
  font-size: 12px;
}

.head-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}

.paper-table {
  border: 1px solid var(--line);
  border-radius: var(--radius);
  background: var(--surface);
  overflow: hidden;
  cursor: pointer;
}

.paper-name {
  font-weight: 600;
  font-size: 13px;
}

.best-score {
  margin-left: 6px;
  color: var(--green);
  font-size: 11px;
}

.muted-text {
  color: var(--faint);
  font-size: 11px;
}

.full-width {
  width: 100%;
}

.unit {
  margin-left: 8px;
  color: var(--muted);
  font-size: 11px;
}
</style>
