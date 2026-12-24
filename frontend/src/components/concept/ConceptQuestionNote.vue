<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElMessageBox } from 'element-plus'
import { EditPen, Notebook } from '@element-plus/icons-vue'
import type { ConceptExerciseNote } from '@/types/api'

/**
 * 做题记录里单道题的个人笔记：没有笔记时显示「添加笔记」，保存后展示笔记内容并可编辑/删除。
 * 笔记保存到当前登录账号名下，只对创建者可见。
 */
const props = withDefaults(
  defineProps<{
    note?: ConceptExerciseNote | null
    busy?: boolean
  }>(),
  { note: null, busy: false },
)

const emit = defineEmits<{
  save: [content: string]
  delete: []
}>()

const editing = ref(false)
const draft = ref('')
const pendingNoteId = ref<number | null>(null)

function startEdit() {
  if (props.busy) return
  draft.value = props.note?.content ?? ''
  pendingNoteId.value = props.note?.id ?? null
  editing.value = true
}

function closeEditor() {
  editing.value = false
  draft.value = ''
  pendingNoteId.value = null
}

function cancelEdit() {
  if (props.busy) return
  closeEditor()
}

function submit() {
  const content = draft.value.trim()
  if (!content || props.busy) return
  emit('save', content)
}

async function confirmDelete() {
  if (props.busy) return
  try {
    await ElMessageBox.confirm('删除这道题的笔记？删除后无法恢复。', '删除笔记', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning',
    })
    emit('delete')
  } catch {
    // 取消删除。
  }
}

// 保存成功后父组件会回填服务端返回的新笔记对象；失败时不替换，编辑态保持不变。
watch(
  () => props.note,
  (note) => {
    if (!editing.value || !note) return
    if (pendingNoteId.value === null || note.id === pendingNoteId.value) {
      closeEditor()
    }
  },
)
</script>

<template>
  <div class="question-note">
    <div v-if="editing" class="note-editor">
      <div class="note-head">
        <span class="note-label">
          <el-icon><Notebook /></el-icon>
          {{ note ? '编辑笔记' : '添加笔记' }}
        </span>
        <span class="note-private">仅自己可见</span>
      </div>
      <el-input
        v-model="draft"
        type="textarea"
        :rows="3"
        maxlength="2000"
        show-word-limit
        resize="vertical"
        placeholder="记下这道题的要点、易错点或自己的理解…"
      />
      <div class="note-editor-actions">
        <el-button size="small" :disabled="busy" @click="cancelEdit">取消</el-button>
        <el-button
          size="small"
          type="primary"
          :loading="busy"
          :disabled="!draft.trim()"
          @click="submit"
        >
          保存笔记
        </el-button>
      </div>
    </div>

    <div v-else-if="note" class="note-card">
      <div class="note-head">
        <span class="note-label">
          <el-icon><Notebook /></el-icon>
          我的笔记
        </span>
        <span class="note-private">仅自己可见</span>
        <div class="note-actions">
          <el-button text size="small" :disabled="busy" @click="startEdit">编辑</el-button>
          <el-button text size="small" type="danger" :disabled="busy" @click="confirmDelete">
            删除
          </el-button>
        </div>
      </div>
      <p class="note-content">{{ note.content }}</p>
    </div>

    <button v-else type="button" class="add-note" :disabled="busy" @click="startEdit">
      <el-icon><EditPen /></el-icon>
      添加笔记
    </button>
  </div>
</template>

<style scoped>
.question-note {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px dashed var(--line);
}

.note-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.note-label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--ink-soft);
  font-size: 11px;
  font-weight: 700;
}

.note-label .el-icon {
  color: var(--green);
}

.note-private {
  padding: 1px 6px;
  border-radius: 5px;
  background: var(--surface-3);
  color: var(--faint);
  font-size: 10px;
}

.note-actions {
  display: flex;
  gap: 2px;
  margin-left: auto;
}

.note-card,
.note-editor {
  padding: 11px 13px;
  border: 1px solid var(--line);
  border-left: 3px solid var(--green-2);
  border-radius: 0 9px 9px 0;
  background: var(--surface-2);
}

.note-card .note-head {
  margin-bottom: 6px;
}

.note-content {
  color: var(--ink-soft);
  font-family: var(--font-reading);
  font-size: 14px;
  line-height: 1.7;
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}

.note-editor-actions {
  display: flex;
  justify-content: flex-end;
  gap: 6px;
  margin-top: 9px;
}

.add-note {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 2px;
  border: 0;
  background: transparent;
  color: var(--muted);
  font-size: 11px;
  cursor: pointer;
  transition: color 0.15s ease;
}

.add-note:hover:not(:disabled) {
  color: var(--green);
}

.add-note:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}
</style>
