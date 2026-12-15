<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { conceptApi } from '@/api'
import { errorMessage } from '@/utils/error'
import { buildConceptSelectOptions, type ConceptSelectOption } from '@/utils/conceptTree'

withDefaults(
  defineProps<{
    modelValue: number | null
    placeholder?: string
  }>(),
  { placeholder: '选择来源概念知识点' },
)

const emit = defineEmits<{ 'update:modelValue': [value: number | null] }>()

const options = ref<ConceptSelectOption[]>([])
const loading = ref(false)

async function loadTree() {
  loading.value = true
  try {
    const tree = await conceptApi.tree()
    options.value = buildConceptSelectOptions(tree.root)
  } catch (err) {
    ElMessage.error(errorMessage(err, '加载概念知识树失败'))
  } finally {
    loading.value = false
  }
}

onMounted(loadTree)
</script>

<template>
  <el-tree-select
    :model-value="modelValue"
    :data="options"
    node-key="id"
    value-key="id"
    :props="{ label: 'name', children: 'children', disabled: 'disabled' }"
    check-strictly
    :render-after-expand="false"
    filterable
    clearable
    :loading="loading"
    :placeholder="placeholder"
    style="width: 100%"
    @update:model-value="emit('update:modelValue', $event ?? null)"
  />
</template>
