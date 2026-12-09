<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft } from '@element-plus/icons-vue'
import { conceptApi } from '@/api'
import MarkdownEditor from '@/components/common/MarkdownEditor.vue'
import { buildParentOptions, findConceptNode } from '@/utils/conceptTree'
import { errorMessage } from '@/utils/error'
import type { ConceptNodeDetail, ConceptTree } from '@/types/api'

const route = useRoute()
const router = useRouter()

const isEdit = computed(() => route.name === 'concept-edit')
const nodeId = computed(() => {
  const raw = route.params.id
  const value = Array.isArray(raw) ? raw[0] : raw
  const id = Number(value)
  return Number.isFinite(id) ? id : null
})

const tree = ref<ConceptTree | null>(null)
const detail = ref<ConceptNodeDetail | null>(null)
const loading = ref(true)
const error = ref('')
const saving = ref(false)
const skipLeaveGuard = ref(false)

const draft = reactive({
  name: '',
  parentId: null as number | null,
  summary: '',
  contentMd: '',
})
const baseline = ref('')

const nodeType = computed(() => detail.value?.nodeType ?? 'KNOWLEDGE')
const isKnowledge = computed(() => nodeType.value === 'KNOWLEDGE')

const formTitle = computed(() => {
  if (!isEdit.value) return '新增知识节点'
  if (!detail.value) return '编辑节点'
  return isKnowledge.value ? '编辑知识节点' : '编辑目录'
})

const eyebrow = computed(() => {
  if (!isEdit.value) return 'NEW KNOWLEDGE'
  if (!detail.value) return 'EDIT NODE'
  return isKnowledge.value ? 'EDIT KNOWLEDGE' : 'EDIT DIRECTORY'
})

const parentOptions = computed(() => {
  if (!tree.value) return []
  return buildParentOptions(tree.value.root, isEdit.value ? nodeId.value ?? undefined : undefined)
})

function snapshot() {
  return JSON.stringify(draft)
}

const isDirty = computed(() => baseline.value !== '' && snapshot() !== baseline.value)

function parseQueryNumber(value: unknown): number | null {
  const raw = Array.isArray(value) ? value[0] : value
  if (typeof raw !== 'string' || raw === '') return null
  const parsed = Number(raw)
  return Number.isFinite(parsed) ? parsed : null
}

function returnTargetId() {
  if (isEdit.value) return nodeId.value
  return draft.parentId ?? tree.value?.root.id ?? null
}

async function confirmDiscard(): Promise<boolean> {
  if (!isDirty.value) return true
  try {
    await ElMessageBox.confirm('当前表单尚未保存，确定离开吗？', '未保存的修改', {
      confirmButtonText: '离开',
      cancelButtonText: '继续编辑',
      type: 'warning',
    })
    return true
  } catch {
    return false
  }
}

function backToConcepts(targetId?: number | null) {
  const id = targetId ?? returnTargetId()
  if (id != null) {
    router.push({ name: 'concepts', query: { nodeId: id } })
  } else {
    router.push({ name: 'concepts' })
  }
}

async function close() {
  if (!(await confirmDiscard())) return
  skipLeaveGuard.value = true
  backToConcepts()
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    if (isEdit.value) {
      if (nodeId.value == null) {
        error.value = '节点不存在'
        return
      }
      const [treeData, node] = await Promise.all([
        conceptApi.tree(),
        conceptApi.node(nodeId.value),
      ])
      tree.value = treeData
      if (node.nodeType === 'ROOT') {
        error.value = '根节点不能编辑'
        return
      }
      detail.value = node
      draft.name = node.name
      draft.parentId = node.parentId ?? treeData.root.id
      draft.summary = node.summary ?? ''
      draft.contentMd = node.contentMd ?? ''
    } else {
      const treeData = await conceptApi.tree()
      tree.value = treeData
      const requested = parseQueryNumber(route.query.parentId)
      draft.parentId =
        requested != null && findConceptNode(treeData.root, requested)
          ? requested
          : treeData.root.id
    }

    baseline.value = snapshot()
  } catch (err) {
    error.value = errorMessage(err, '加载节点失败')
  } finally {
    loading.value = false
  }
}

async function save() {
  const name = draft.name.trim()
  if (!name) {
    ElMessage.warning('请填写节点名称')
    return
  }
  const parentId = draft.parentId ?? tree.value?.root.id
  if (parentId == null) {
    ElMessage.warning('请选择上级节点')
    return
  }
  if (isKnowledge.value && !draft.contentMd.trim()) {
    ElMessage.warning('请填写讲义内容')
    return
  }

  const summary = isKnowledge.value ? draft.summary.trim() || null : null
  saving.value = true
  try {
    let saved: ConceptNodeDetail
    if (isEdit.value) {
      const id = nodeId.value
      if (id == null) return
      saved = await conceptApi.updateNode(id, {
        parentId,
        name,
        summary,
        contentMd: isKnowledge.value ? draft.contentMd : null,
      })
      ElMessage.success('节点已更新')
    } else {
      saved = await conceptApi.createNode({
        parentId,
        name,
        summary,
        contentMd: draft.contentMd,
      })
      ElMessage.success('知识节点已创建')
    }

    baseline.value = snapshot()
    skipLeaveGuard.value = true
    router.push({ name: 'concepts', query: { nodeId: saved.id } })
  } catch (err) {
    ElMessage.error(errorMessage(err, '保存失败'))
  } finally {
    saving.value = false
  }
}

onBeforeRouteLeave(async () => {
  if (skipLeaveGuard.value || !isDirty.value) return true
  try {
    await ElMessageBox.confirm('当前表单尚未保存，确定离开吗？', '未保存的修改', {
      confirmButtonText: '离开',
      cancelButtonText: '继续编辑',
      type: 'warning',
    })
    return true
  } catch {
    return false
  }
})

onMounted(load)
</script>

<template>
  <div class="page concept-form-page">
    <header class="form-head">
      <div class="form-head-main">
        <button type="button" class="back-link" @click="close">
          <el-icon><ArrowLeft /></el-icon>
          返回概念知识
        </button>
        <p class="eyebrow">{{ eyebrow }}</p>
        <h1 class="page-title">{{ formTitle }}</h1>
      </div>
      <div class="form-head-actions">
        <el-button @click="close">取消</el-button>
        <el-button
          type="primary"
          :loading="saving"
          :disabled="loading || Boolean(error)"
          @click="save"
        >
          保存
        </el-button>
      </div>
    </header>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="8" />
    </div>

    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <el-button @click="backToConcepts()">返回概念知识</el-button>
    </div>

    <el-form
      v-else
      label-position="top"
      class="form-shell card"
      @submit.prevent="save"
    >
      <div class="meta-grid">
        <el-form-item label="节点名称" required>
          <el-input
            v-model="draft.name"
            maxlength="120"
            show-word-limit
            placeholder="例如 一般现在时"
          />
        </el-form-item>

        <el-form-item label="上级节点" required>
          <el-tree-select
            v-model="draft.parentId"
            :data="parentOptions"
            node-key="id"
            value-key="id"
            :props="{ label: 'name', children: 'children' }"
            check-strictly
            default-expand-all
            :render-after-expand="false"
            :clearable="false"
            placeholder="选择上级节点"
            style="width: 100%"
          />
        </el-form-item>
      </div>

      <el-form-item v-if="isKnowledge" label="摘要" class="summary-field">
        <el-input
          v-model="draft.summary"
          type="textarea"
          :rows="2"
          maxlength="500"
          show-word-limit
          resize="none"
          placeholder="用一两句话概括这个知识点，会展示在概念知识页。"
        />
      </el-form-item>

      <div v-if="isKnowledge" class="editor-field">
        <div class="field-label">
          <span>讲义</span>
          <span class="field-hint">Markdown · 左侧编辑，右侧实时预览</span>
        </div>
        <MarkdownEditor v-model="draft.contentMd" fill class="editor" />
      </div>

      <p v-else class="directory-hint">目录节点只用于组织概念，不包含摘要和讲义。</p>
    </el-form>
  </div>
</template>

<style scoped>
.concept-form-page {
  display: flex;
  flex-direction: column;
}

.form-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 24px;
  margin-bottom: 20px;
}

.form-head-main {
  min-width: 0;
}

.back-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-bottom: 12px;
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

.form-head-actions {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 10px;
}

.form-shell {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
  padding: 18px 20px 20px;
}

.meta-grid {
  display: grid;
  flex: 0 0 auto;
  grid-template-columns: minmax(0, 1.2fr) minmax(0, 1fr);
  gap: 0 16px;
}

.meta-grid :deep(.el-form-item),
.summary-field {
  margin-bottom: 14px;
}

.summary-field {
  flex: 0 0 auto;
}

.editor-field {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
}

.field-label {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
  color: var(--ink-soft);
  font-size: 13px;
  font-weight: 600;
}

.field-label > span:first-child::after {
  margin-left: 3px;
  color: var(--rose);
  content: '*';
}

.field-hint {
  color: var(--faint);
  font-size: 10px;
  font-weight: 400;
}

.editor {
  flex: 1;
  min-height: 0;
}

.directory-hint {
  margin: 0;
  padding: 14px 16px;
  border: 1px dashed var(--line);
  border-radius: 10px;
  color: var(--muted);
  font-size: 12px;
}

@media (min-width: 1001px) {
  .concept-form-page {
    height: calc(100vh - var(--topbar-height, 80px) - 92px);
    min-height: 620px;
  }
}

@media (max-width: 1000px) {
  .form-head {
    align-items: flex-start;
    flex-direction: column;
    gap: 14px;
  }

  .form-head-actions {
    width: 100%;
    justify-content: flex-end;
  }

  .form-shell {
    padding: 16px;
  }

  .meta-grid {
    grid-template-columns: 1fr;
  }
}
</style>
