<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { readingApi } from '@/api'
import { errorMessage } from '@/utils/error'
import type { ReadingTag } from '@/types/api'

type TagGroup = ReadingTag['group']

const GROUP_META: Record<TagGroup, { title: string; eyebrow: string; description: string }> = {
  DOC_TYPE: {
    title: '文档类型',
    eyebrow: 'READING',
    description: '导入文章时可选的文档类型；停用后不再出现在导入选项中，已有文章保留原标签。',
  },
  PAPER_DIFFICULTY: {
    title: '试卷难度',
    eyebrow: 'GRAMMAR PAPERS',
    description: '语法闯关三张试卷的难度标签；试卷生成后通过标签展示难度，改名会同步到试卷。',
  },
}

const tags = ref<ReadingTag[]>([])
const loading = ref(true)
const error = ref('')
const dialogOpen = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)
const form = ref({ name: '', group: 'DOC_TYPE' as TagGroup, sortOrder: null as number | null })

const docTags = computed(() => tags.value.filter((tag) => tag.group === 'DOC_TYPE'))
const paperTags = computed(() => tags.value.filter((tag) => tag.group === 'PAPER_DIFFICULTY'))

async function load() {
  loading.value = true
  error.value = ''
  try {
    tags.value = await readingApi.tags()
  } catch (err) {
    error.value = errorMessage(err, '加载标签失败')
  } finally {
    loading.value = false
  }
}

function openCreate(group: TagGroup) {
  editingId.value = null
  form.value = { name: '', group, sortOrder: null }
  dialogOpen.value = true
}

function openEdit(tag: ReadingTag) {
  editingId.value = tag.id
  form.value = { name: tag.name, group: tag.group, sortOrder: tag.sortOrder }
  dialogOpen.value = true
}

async function saveTag() {
  const name = form.value.name.trim()
  if (!name) {
    ElMessage.warning('请填写标签名称')
    return
  }
  saving.value = true
  try {
    if (editingId.value == null) {
      await readingApi.createTag({
        name,
        group: form.value.group,
        sortOrder: form.value.sortOrder ?? undefined,
      })
      ElMessage.success('标签已新增')
    } else {
      await readingApi.updateTag(editingId.value, {
        name,
        group: form.value.group,
        sortOrder: form.value.sortOrder ?? undefined,
      })
      ElMessage.success('标签已更新')
    }
    dialogOpen.value = false
    await load()
  } catch (err) {
    ElMessage.error(errorMessage(err, '保存失败'))
  } finally {
    saving.value = false
  }
}

async function toggleTag(tag: ReadingTag) {
  if (tag.enabled && tag.group === 'DOC_TYPE' && tag.articleCount > 0) {
    try {
      await ElMessageBox.confirm(
        `「${tag.name}」下还有 ${tag.articleCount} 篇文章，停用后导入时不再可选，但已有文章保持原标签。确认停用？`,
        '停用标签',
        { confirmButtonText: '停用', cancelButtonText: '取消', type: 'warning' },
      )
    } catch {
      return
    }
  }
  if (tag.enabled && tag.group === 'PAPER_DIFFICULTY' && tag.paperCount > 0) {
    try {
      await ElMessageBox.confirm(
        `「${tag.name}」已被 ${tag.paperCount} 张试卷引用，停用不会改写已生成的试卷，但会从新的难度选择中隐藏。确认停用？`,
        '停用标签',
        { confirmButtonText: '停用', cancelButtonText: '取消', type: 'warning' },
      )
    } catch {
      return
    }
  }
  try {
    const updated = await readingApi.setTagStatus(tag.id, !tag.enabled)
    Object.assign(tag, updated)
    ElMessage.success(updated.enabled ? `「${tag.name}」已启用` : `「${tag.name}」已停用`)
  } catch (err) {
    ElMessage.error(errorMessage(err, '操作失败'))
  }
}

function usage(tag: ReadingTag) {
  return tag.group === 'DOC_TYPE' ? `${tag.articleCount} 篇` : `${tag.paperCount} 张`
}

onMounted(load)
</script>

<template>
  <div class="page tag-manage-page">
    <header class="page-header">
      <div>
        <p class="eyebrow">TAGS</p>
        <h1 class="page-title">标签管理</h1>
        <p class="page-subtitle">
          阅读文档类型和语法试卷难度共用一套标签。两个分组分别维护，互不影响。
        </p>
      </div>
    </header>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="8" />
    </div>
    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <el-button @click="load">重试</el-button>
    </div>

    <template v-else>
      <section
        v-for="group in (['DOC_TYPE', 'PAPER_DIFFICULTY'] as TagGroup[])"
        :key="group"
        class="tag-group"
      >
        <div class="group-head">
          <div>
            <p class="eyebrow">{{ GROUP_META[group].eyebrow }}</p>
            <h2 class="group-title">{{ GROUP_META[group].title }}</h2>
            <p class="group-sub">{{ GROUP_META[group].description }}</p>
          </div>
          <el-button type="primary" plain @click="openCreate(group)">
            <el-icon><Plus /></el-icon>
            新增{{ GROUP_META[group].title }}标签
          </el-button>
        </div>

        <div class="card">
          <el-table
            :data="group === 'DOC_TYPE' ? docTags : paperTags"
            style="width: 100%"
          >
            <el-table-column prop="sortOrder" label="排序" width="84" />
            <el-table-column prop="name" label="标签名称" min-width="180" />
            <el-table-column label="使用量" width="110">
              <template #default="{ row }">{{ usage(row as ReadingTag) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="row.enabled ? 'success' : 'info'" size="small" effect="light">
                  {{ row.enabled ? '启用中' : '已停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="180" align="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openEdit(row as ReadingTag)">编辑</el-button>
                <el-button
                  link
                  :type="row.enabled ? 'warning' : 'success'"
                  @click="toggleTag(row as ReadingTag)"
                >
                  {{ row.enabled ? '停用' : '启用' }}
                </el-button>
              </template>
            </el-table-column>
            <template #empty>
              <div class="empty">
                <span class="empty-icon">#</span>
                <strong>这个分组还没有标签</strong>
                <el-button type="primary" plain @click="openCreate(group)">
                  新增第一个
                </el-button>
              </div>
            </template>
          </el-table>
        </div>
      </section>
    </template>

    <el-dialog
      v-model="dialogOpen"
      :title="editingId == null ? '新增标签' : '编辑标签'"
      width="min(440px, 92vw)"
    >
      <el-form label-position="top" @submit.prevent="saveTag">
        <el-form-item label="所属分组">
          <span class="group-readonly">{{ GROUP_META[form.group].title }}</span>
        </el-form-item>
        <el-form-item label="标签名称" required>
          <el-input v-model="form.name" maxlength="40" placeholder="例如 外刊精读" show-word-limit />
        </el-form-item>
        <el-form-item label="排序（数字越小越靠前，留空自动排到最后）">
          <el-input-number
            v-model="form.sortOrder"
            :min="0"
            :max="9999"
            placeholder="自动"
            style="width: 100%"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveTag">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.card {
  overflow: hidden;
}

.tag-group + .tag-group {
  margin-top: 28px;
}

.group-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 12px;
}

.group-title {
  margin-top: 3px;
  font-family: var(--font-reading);
  font-size: 24px;
  font-weight: 600;
  letter-spacing: -0.02em;
}

.group-sub {
  max-width: 680px;
  margin-top: 4px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.65;
}

.group-readonly {
  color: var(--muted);
  font-size: 12px;
}

.tag-manage-page :deep(.el-table) {
  --el-table-border-color: var(--line);
  --el-table-bg-color: transparent;
  --el-table-tr-bg-color: transparent;
  --el-table-header-bg-color: var(--surface-2);
  --el-table-row-hover-bg-color: var(--surface-2);
  --el-table-text-color: var(--ink);
  --el-table-header-text-color: var(--muted);
}

.tag-manage-page :deep(.el-table th.el-table__cell) {
  font-size: 12px;
  font-weight: 700;
}

@media (max-width: 760px) {
  .group-head {
    align-items: flex-start;
    flex-direction: column;
  }
}
</style>
