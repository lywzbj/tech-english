<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import {
  Delete,
  Document,
  Edit,
  Folder,
  FolderAdd,
  FolderOpened,
  Plus,
} from '@element-plus/icons-vue'
import type { ConceptTreeNode } from '@/types/api'

const props = defineProps<{
  root: ConceptTreeNode
  selectedId: number | null
}>()

const emit = defineEmits<{
  select: [node: ConceptTreeNode]
  createDirectory: [parent: ConceptTreeNode]
  createNode: [parent: ConceptTreeNode]
  edit: [node: ConceptTreeNode]
  remove: [node: ConceptTreeNode]
}>()

const treeRef = ref<{ setCurrentKey: (key?: string | number) => void } | null>(null)

watch(
  () => [props.root, props.selectedId] as const,
  async () => {
    await nextTick()
    treeRef.value?.setCurrentKey(props.selectedId ?? undefined)
  },
  { immediate: true },
)

function iconFor(node: ConceptTreeNode) {
  if (node.nodeType === 'ROOT') return FolderOpened
  if (node.nodeType === 'DIRECTORY') return Folder
  return Document
}

function handleNodeClick(node: ConceptTreeNode) {
  emit('select', node)
}

function handleRemove(node: ConceptTreeNode) {
  if (node.nodeType === 'ROOT' || node.children.length > 0) return
  emit('remove', node)
}
</script>

<template>
  <aside class="tree-panel card">
    <header class="tree-head">
      <div>
        <p class="eyebrow">KNOWLEDGE TREE</p>
        <h2 class="tree-title">概念体系</h2>
      </div>
      <el-button type="primary" size="small" @click="emit('createDirectory', root)">
        <el-icon><FolderAdd /></el-icon>
        新增目录
      </el-button>
    </header>

    <div class="tree-scroll">
      <el-tree
        ref="treeRef"
        :data="[root]"
        node-key="id"
        :props="{ label: 'name', children: 'children' }"
        default-expand-all
        highlight-current
        :expand-on-click-node="false"
        @node-click="handleNodeClick"
      >
        <template #default="{ data }">
          <span class="tree-row">
            <el-icon class="tree-icon" :class="data.nodeType.toLowerCase()">
              <component :is="iconFor(data)" />
            </el-icon>
            <span class="tree-name">{{ data.name }}</span>
            <span v-if="data.nodeType === 'KNOWLEDGE'" class="tree-badge">讲义</span>

            <span class="tree-actions">
              <button
                type="button"
                class="tree-action"
                title="新增子目录"
                aria-label="新增子目录"
                @click.stop="emit('createDirectory', data)"
              >
                <el-icon><FolderAdd /></el-icon>
              </button>
              <button
                type="button"
                class="tree-action"
                title="新增知识节点"
                aria-label="新增知识节点"
                @click.stop="emit('createNode', data)"
              >
                <el-icon><Plus /></el-icon>
              </button>
              <button
                v-if="data.nodeType !== 'ROOT'"
                type="button"
                class="tree-action"
                title="编辑"
                aria-label="编辑"
                @click.stop="emit('edit', data)"
              >
                <el-icon><Edit /></el-icon>
              </button>
              <button
                v-if="data.nodeType !== 'ROOT'"
                type="button"
                class="tree-action danger"
                :disabled="data.children.length > 0"
                :title="data.children.length > 0 ? '请先删除或移动子节点' : '删除'"
                aria-label="删除"
                @click.stop="handleRemove(data)"
              >
                <el-icon><Delete /></el-icon>
              </button>
            </span>
          </span>
        </template>
      </el-tree>
    </div>
  </aside>
</template>

<style scoped>
.tree-panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.tree-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 12px;
  padding: 18px 18px 14px;
  border-bottom: 1px solid var(--line);
}

.tree-head .eyebrow {
  margin-bottom: 4px;
}

.tree-title {
  font-family: var(--font-reading);
  font-size: 22px;
  font-weight: 600;
  letter-spacing: -0.02em;
}

.tree-scroll {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 10px 10px 16px;
}

.tree-row {
  display: flex;
  align-items: center;
  gap: 7px;
  width: 100%;
  min-width: 0;
  padding-right: 4px;
}

.tree-icon {
  flex: 0 0 auto;
  color: var(--muted);
  font-size: 15px;
}

.tree-icon.root {
  color: var(--green);
}

.tree-icon.knowledge {
  color: var(--green-2);
}

.tree-name {
  min-width: 0;
  flex: 1;
  overflow: hidden;
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tree-badge {
  flex: 0 0 auto;
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--green-soft);
  color: var(--green);
  font-size: 8px;
  font-weight: 700;
}

.tree-actions {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 1px;
  opacity: 0;
  transition: opacity 120ms ease;
}

.tree-row:hover .tree-actions,
.tree-row:focus-within .tree-actions {
  opacity: 1;
}

.tree-action {
  display: grid;
  place-items: center;
  width: 22px;
  height: 22px;
  padding: 0;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--faint);
  font-size: 12px;
  cursor: pointer;
}

.tree-action:hover:not(:disabled) {
  background: var(--surface-3);
  color: var(--ink);
}

.tree-action.danger:hover:not(:disabled) {
  background: var(--rose-soft);
  color: var(--rose);
}

.tree-action:disabled {
  cursor: not-allowed;
  opacity: 0.3;
}

/* 触屏没有 hover：操作按钮常驻，保证仍可新增/编辑。 */
@media (hover: none) {
  .tree-actions {
    opacity: 1;
  }
}

.tree-panel :deep(.el-tree) {
  background: transparent;
  color: var(--ink);
  --el-tree-node-hover-bg-color: var(--surface-2);
}

.tree-panel :deep(.el-tree-node__content) {
  height: auto;
  min-height: 34px;
  padding-right: 2px;
  border-radius: 8px;
}

.tree-panel :deep(.el-tree-node.is-current > .el-tree-node__content) {
  background: var(--green-soft);
}

.tree-panel :deep(.el-tree-node.is-current > .el-tree-node__content .tree-name) {
  color: var(--green);
  font-weight: 600;
}

.tree-panel :deep(.el-tree-node__expand-icon) {
  color: var(--faint);
}

.tree-panel :deep(.el-tree-node__expand-icon.is-leaf) {
  color: transparent;
}
</style>
