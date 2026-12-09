<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { conceptApi } from '@/api'
import ConceptNodePanel from '@/components/concept/ConceptNodePanel.vue'
import ConceptTreePanel from '@/components/concept/ConceptTreePanel.vue'
import { findConceptNode } from '@/utils/conceptTree'
import { errorMessage } from '@/utils/error'
import type { ConceptNodeDetail, ConceptTree, ConceptTreeNode } from '@/types/api'

const route = useRoute()
const router = useRouter()

const tree = ref<ConceptTree | null>(null)
const loading = ref(true)
const error = ref('')
const selectedId = ref<number | null>(null)
const detail = ref<ConceptNodeDetail | null>(null)
const detailLoading = ref(false)

const directoryDialogOpen = ref(false)
const directoryParent = ref<ConceptTreeNode | null>(null)
const directoryName = ref('')
const directorySaving = ref(false)

let detailRequest = 0

const selectedNode = computed(() => {
  if (!tree.value || selectedId.value == null) return null
  return findConceptNode(tree.value.root, selectedId.value)
})

function parseQueryNodeId(): number | null {
  const raw = Array.isArray(route.query.nodeId) ? route.query.nodeId[0] : route.query.nodeId
  if (typeof raw !== 'string' || raw === '') return null
  const id = Number(raw)
  return Number.isFinite(id) ? id : null
}

function syncQuery(id: number) {
  if (parseQueryNodeId() === id) return
  router.replace({ name: 'concepts', query: { ...route.query, nodeId: String(id) } })
}

async function loadDetail(id: number) {
  const request = ++detailRequest
  detailLoading.value = true
  detail.value = null
  try {
    const result = await conceptApi.node(id)
    if (request !== detailRequest) return
    detail.value = result
  } catch (err) {
    if (request === detailRequest) {
      ElMessage.error(errorMessage(err, '加载节点失败'))
    }
  } finally {
    if (request === detailRequest) {
      detailLoading.value = false
    }
  }
}

async function loadTree(targetId?: number) {
  const initial = tree.value == null
  if (initial) loading.value = true
  error.value = ''
  try {
    const data = await conceptApi.tree()
    tree.value = data
    const queryId = parseQueryNodeId()
    const target =
      targetId != null && findConceptNode(data.root, targetId)
        ? targetId
        : queryId != null && findConceptNode(data.root, queryId)
          ? queryId
          : data.root.id
    selectedId.value = target
    syncQuery(target)
    await loadDetail(target)
  } catch (err) {
    const message = errorMessage(err, '加载概念知识树失败')
    if (initial) {
      error.value = message
    } else {
      ElMessage.error(message)
    }
  } finally {
    if (initial) {
      loading.value = false
    }
  }
}

async function selectNode(node: ConceptTreeNode) {
  if (node.id === selectedId.value) return
  selectedId.value = node.id
  syncQuery(node.id)
  await loadDetail(node.id)
}

function enterCreateNode(parent: ConceptTreeNode) {
  router.push({ name: 'concept-create', query: { parentId: String(parent.id) } })
}

function enterEdit(node: ConceptTreeNode) {
  if (node.nodeType === 'ROOT') {
    ElMessage.warning('根节点不能编辑')
    return
  }
  router.push({ name: 'concept-edit', params: { id: node.id } })
}

function openStudy(node: ConceptTreeNode) {
  router.push({ name: 'concept-study', params: { id: node.id } })
}

function openDirectoryDialog(parent: ConceptTreeNode) {
  directoryParent.value = parent
  directoryName.value = ''
  directoryDialogOpen.value = true
}

async function saveDirectory() {
  const name = directoryName.value.trim()
  if (!name) {
    ElMessage.warning('请填写目录名称')
    return
  }
  const parentId = directoryParent.value?.id ?? tree.value?.root.id
  if (parentId == null) return
  directorySaving.value = true
  try {
    const saved = await conceptApi.createDirectory({ parentId, name })
    directoryDialogOpen.value = false
    ElMessage.success('目录已创建')
    await loadTree(saved.id)
  } catch (err) {
    ElMessage.error(errorMessage(err, '创建目录失败'))
  } finally {
    directorySaving.value = false
  }
}

async function removeNode(node: ConceptTreeNode) {
  if (node.nodeType === 'ROOT') {
    ElMessage.warning('根节点不能删除')
    return
  }
  if (node.children.length > 0) {
    ElMessage.warning('请先删除或移动子节点')
    return
  }
  try {
    await ElMessageBox.confirm(
      `删除「${node.name}」后不可恢复，节点下的讲义笔记也会一并删除，确认删除？`,
      '删除节点',
      {
        confirmButtonText: '删除',
        cancelButtonText: '取消',
        type: 'warning',
      },
    )
  } catch {
    return
  }

  try {
    const nextId =
      selectedId.value === node.id
        ? node.parentId ?? tree.value?.root.id
        : selectedId.value ?? undefined
    await conceptApi.removeNode(node.id)
    ElMessage.success('节点已删除')
    await loadTree(nextId)
  } catch (err) {
    ElMessage.error(errorMessage(err, '删除失败'))
  }
}

onMounted(() => loadTree())
</script>

<template>
  <div class="page concept-page">
    <header class="page-header">
      <div>
        <p class="eyebrow">CONCEPT KNOWLEDGE</p>
        <h1 class="page-title">概念知识</h1>
        <p class="page-subtitle">
          左侧选择节点查看名称和摘要，点「开始学习」进入独立讲义页；节点悬浮后可新增子目录/知识节点、编辑或删除。概念树全局共享。
        </p>
      </div>
    </header>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="8" />
    </div>
    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <el-button @click="loadTree()">重试</el-button>
    </div>
    <div v-else-if="tree" class="concept-layout">
      <ConceptTreePanel
        class="tree-column"
        :root="tree.root"
        :selected-id="selectedId"
        @select="selectNode"
        @create-directory="openDirectoryDialog"
        @create-node="enterCreateNode"
        @edit="enterEdit"
        @remove="removeNode"
      />
      <ConceptNodePanel
        class="node-column"
        :node="selectedNode"
        :detail="detail"
        :root="tree.root"
        :detail-loading="detailLoading"
        @study="openStudy"
      />
    </div>

    <el-dialog v-model="directoryDialogOpen" title="新增目录" width="min(440px, 92vw)">
      <el-form label-position="top" @submit.prevent="saveDirectory">
        <el-form-item label="上级节点">
          <el-input :model-value="directoryParent?.name ?? '根目录'" disabled />
        </el-form-item>
        <el-form-item label="目录名称" required>
          <el-input
            v-model="directoryName"
            maxlength="120"
            show-word-limit
            placeholder="例如 英语语法、计算机网络"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="directoryDialogOpen = false">取消</el-button>
        <el-button type="primary" :loading="directorySaving" @click="saveDirectory">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
@media (min-width: 1001px) {
  .concept-page {
    display: flex;
    flex-direction: column;
    height: calc(100vh - var(--topbar-height, 80px) - 92px);
    min-height: 520px;
  }

  .concept-page .page-header {
    flex: 0 0 auto;
  }

  .concept-layout {
    display: grid;
    flex: 1;
    grid-template-columns: minmax(260px, 320px) minmax(0, 1fr);
    gap: 20px;
    min-height: 0;
  }

  .concept-layout > * {
    min-height: 0;
  }
}

@media (max-width: 1000px) {
  .concept-layout {
    display: grid;
    grid-template-columns: 1fr;
    gap: 16px;
  }

  .tree-column {
    max-height: 46vh;
  }
}
</style>
