<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { ElMessage } from 'element-plus'
import { ArrowLeft } from '@element-plus/icons-vue'
import ConceptExerciseResult from '@/components/concept/ConceptExerciseResult.vue'
import ConceptQuestionNote from '@/components/concept/ConceptQuestionNote.vue'
import { conceptExerciseApi } from '@/api'
import { errorMessage } from '@/utils/error'
import type { ConceptExerciseAttemptDetail, ConceptExerciseNote } from '@/types/api'

const route = useRoute()
const router = useRouter()

const setId = computed(() => Number(route.params.setId))
const attemptId = computed(() => Number(route.params.attemptId))
const detail = ref<ConceptExerciseAttemptDetail | null>(null)
const notesByIndex = ref<Record<number, ConceptExerciseNote>>({})
const noteBusy = reactive<Record<number, boolean>>({})
const loading = ref(true)
const error = ref('')

function fmtDate(value: string): string {
  return dayjs(value).format('YYYY-MM-DD HH:mm')
}

function noteFor(index: number): ConceptExerciseNote | null {
  return notesByIndex.value[index] ?? null
}

async function load() {
  if (!Number.isFinite(setId.value) || !Number.isFinite(attemptId.value)) {
    error.value = '做题记录不存在'
    loading.value = false
    return
  }
  loading.value = true
  error.value = ''
  try {
    const [attemptDetail, notes] = await Promise.all([
      conceptExerciseApi.attempt(setId.value, attemptId.value),
      conceptExerciseApi.notes(setId.value, attemptId.value),
    ])
    detail.value = attemptDetail
    notesByIndex.value = Object.fromEntries(notes.map((note) => [note.questionIndex, note]))
  } catch (err) {
    error.value = errorMessage(err, '加载做题记录失败')
    detail.value = null
    notesByIndex.value = {}
  } finally {
    loading.value = false
  }
}

async function saveNote(index: number, content: string) {
  if (noteBusy[index]) return
  noteBusy[index] = true
  try {
    const existing = notesByIndex.value[index]
    const saved = existing
      ? await conceptExerciseApi.updateNote(existing.id, content)
      : await conceptExerciseApi.createNote(setId.value, attemptId.value, {
          questionIndex: index,
          content,
        })
    notesByIndex.value = { ...notesByIndex.value, [index]: saved }
    ElMessage.success('笔记已保存')
  } catch (err) {
    ElMessage.error(errorMessage(err, '保存笔记失败，请重试'))
  } finally {
    noteBusy[index] = false
  }
}

async function removeNote(index: number) {
  const existing = notesByIndex.value[index]
  if (!existing || noteBusy[index]) return
  noteBusy[index] = true
  try {
    await conceptExerciseApi.removeNote(existing.id)
    const next = { ...notesByIndex.value }
    delete next[index]
    notesByIndex.value = next
    ElMessage.success('笔记已删除')
  } catch (err) {
    ElMessage.error(errorMessage(err, '删除笔记失败，请重试'))
  } finally {
    noteBusy[index] = false
  }
}

function backToHistory() {
  router.push({ name: 'concept-exercise-history', params: { setId: setId.value } })
}

function openPractice() {
  router.push({ name: 'concept-exercise', params: { setId: setId.value } })
}

function backToStudy() {
  if (!detail.value) return
  router.push({ name: 'concept-study', params: { id: detail.value.conceptNodeId } })
}

onMounted(load)
</script>

<template>
  <div class="page concept-attempt-page">
    <div class="attempt-topbar">
      <button type="button" class="back-link" @click="backToHistory">
        <el-icon><ArrowLeft /></el-icon>
        返回做题记录
      </button>
    </div>

    <div v-if="loading" class="card card-pad">
      <el-skeleton animated :rows="9" />
    </div>

    <div v-else-if="error" class="empty">
      <span class="empty-icon">!</span>
      <strong>{{ error }}</strong>
      <div class="error-actions">
        <el-button @click="load">重试</el-button>
        <el-button text @click="backToHistory">返回做题记录</el-button>
      </div>
    </div>

    <template v-else-if="detail">
      <header class="attempt-head card">
        <div class="attempt-copy">
          <div class="attempt-tags">
            <span class="pill green">{{ detail.difficultyLabel }}</span>
            <span class="pill">{{ detail.totalQuestions }} 题 · {{ detail.maxScore }} 分</span>
            <span class="pill">交卷于 {{ fmtDate(detail.submittedAt) }}</span>
          </div>
          <h1>{{ detail.conceptName }}</h1>
          <p>这是保存下来的作答记录，题目、你的答案、正确答案和解析都与交卷时一致；每道题可以添加自己的笔记，笔记仅创建者可见。</p>
        </div>
      </header>

      <ConceptExerciseResult :result="detail.result">
        <template #item-footer="{ item }">
          <ConceptQuestionNote
            :note="noteFor(item.index)"
            :busy="Boolean(noteBusy[item.index])"
            @save="(content) => saveNote(item.index, content)"
            @delete="removeNote(item.index)"
          />
        </template>
        <div class="result-actions">
          <el-button @click="backToHistory">返回记录</el-button>
          <el-button @click="openPractice">再练一次</el-button>
          <el-button type="primary" @click="backToStudy">返回讲义</el-button>
        </div>
      </ConceptExerciseResult>
    </template>
  </div>
</template>

<style scoped>
.concept-attempt-page {
  max-width: 920px;
  margin: 0 auto;
}

.attempt-topbar {
  margin-bottom: 14px;
}

.back-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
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

.error-actions {
  display: flex;
  gap: 8px;
}

.attempt-head {
  padding: 20px 24px;
  margin-bottom: 16px;
}

.attempt-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin-bottom: 10px;
}

.attempt-copy h1 {
  font-family: var(--font-reading);
  font-size: clamp(24px, 3vw, 32px);
  font-weight: 500;
  letter-spacing: -0.03em;
}

.attempt-copy p {
  margin-top: 7px;
  color: var(--muted);
  font-size: 11px;
  line-height: 1.6;
}

.result-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 16px;
}
</style>
