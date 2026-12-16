<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Close, Plus } from '@element-plus/icons-vue'
import { vocabularyApi } from '@/api'
import { errorMessage } from '@/utils/error'
import { sentenceWithWord } from '@/utils/textMatch'

/**
 * 做题页的「选中单词 → 加入生词本」浮动条。
 * 只收单个单词，不查词、不展示释义：选中即入库，释义留到生词本/复习时再看，
 * 免得做题（尤其是限时试卷）时被查词结果打断。后端保存前会先从离线词库
 * 补齐释义、词性与音标；词库没有的词先收下空释义，之后再补也不会动 SRS 进度。
 */
const props = withDefaults(
  defineProps<{
    /** 选区监听的容器；只有落在它内部的文本才能收词。 */
    root: HTMLElement | null
    /** 单词来源，写入学习事件，例如 concept-practice / exam-practice。 */
    origin: string
    /** 来源名称（知识点名 / 试卷名），随生词一起记录。 */
    sourceDoc?: string
  }>(),
  { sourceDoc: '' },
)

/** 单个英文单词：允许词内连字符与撇号，撇号可能是排版弯撇号。 */
const WORD_PATTERN = /^[A-Za-z][A-Za-z'-]*$/
/** 选区所在的最小区块：题干 / 选项 / 阅读材料 / 小题干，用来抠例句。 */
const BLOCK_SELECTOR = 'p, li, .material-block, .sub-number, .option, blockquote'
const TOOLBAR_WIDTH = 236

const pickedWord = ref('')
const contextSentence = ref('')
const selectionRect = ref<DOMRect | null>(null)
const saving = ref(false)
const visible = computed(() => Boolean(pickedWord.value && selectionRect.value))
/** 选中范围要留着：滚动时用它重算位置，收词时用它把选区清干净。 */
let currentRange: Range | null = null

const toolbarStyle = computed(() => {
  const rect = selectionRect.value
  if (!rect) return {}
  const left = Math.min(
    Math.max(rect.left + rect.width / 2, TOOLBAR_WIDTH / 2 + 12),
    window.innerWidth - TOOLBAR_WIDTH / 2 - 12,
  )
  const above = rect.top > 70
  return {
    left: `${left}px`,
    top: `${above ? rect.top - 50 : rect.bottom + 10}px`,
    transform: 'translateX(-50%)',
  }
})

/** 拖选可能带上两侧标点（"word," / "word"），收词前先剥掉再校验。 */
function singleWord(text: string): string {
  const trimmed = text
    .trim()
    .replace(/^[^A-Za-z]+|[^A-Za-z]+$/g, '')
    .replace(/[\u2018\u2019]/g, "'")
  return WORD_PATTERN.test(trimmed) ? trimmed : ''
}

function hide(clearSelection = false) {
  pickedWord.value = ''
  contextSentence.value = ''
  selectionRect.value = null
  currentRange = null
  if (clearSelection) window.getSelection()?.removeAllRanges()
}

function onMouseUp() {
  const selection = window.getSelection()
  const word = singleWord(selection?.toString() ?? '')
  if (!selection || selection.rangeCount === 0 || !word || !props.root) {
    hide()
    return
  }
  const range = selection.getRangeAt(0)
  // 选区落在这个页面之外（侧边栏、结果面板等）时不弹条，也顺手收起旧的。
  if (!props.root.contains(range.commonAncestorContainer)) {
    hide()
    return
  }
  const anchor =
    range.commonAncestorContainer instanceof Element
      ? range.commonAncestorContainer
      : range.commonAncestorContainer.parentElement
  pickedWord.value = word
  contextSentence.value = sentenceWithWord(anchor?.closest(BLOCK_SELECTOR)?.textContent ?? '', word)
  currentRange = range
  selectionRect.value = range.getBoundingClientRect()
}

/** 滚动（含材料区的内部滚动）时跟着选区走；选区滚出视口就收起，避免浮条悬空。 */
function onScroll() {
  if (!currentRange) return
  const rect = currentRange.getBoundingClientRect()
  if (rect.bottom < 8 || rect.top > window.innerHeight - 8) {
    hide()
    return
  }
  selectionRect.value = rect
}

function onKeyDown(event: KeyboardEvent) {
  if (event.key === 'Escape' && visible.value) hide()
}

async function collect() {
  const word = pickedWord.value
  if (!word || saving.value) return
  saving.value = true
  try {
    const response = await vocabularyApi.batchAdd([
      {
        lemma: word,
        contextSentence: contextSentence.value || undefined,
        origin: props.origin,
        sourceDoc: props.sourceDoc || undefined,
      },
    ])
    if (response.added > 0) {
      ElMessage.success(`已把「${word}」加入生词本`)
    } else {
      ElMessage.info('这个词已经在生词本里了')
    }
    hide(true)
  } catch (err) {
    ElMessage.error(errorMessage(err, '加入生词本失败'))
  } finally {
    saving.value = false
  }
}

// 监听挂在 document 上：选区跑出本页（侧边栏、顶部栏）时也要能把浮条收回去。
onMounted(() => {
  document.addEventListener('mouseup', onMouseUp)
  window.addEventListener('scroll', onScroll, true)
  window.addEventListener('keydown', onKeyDown)
})

onBeforeUnmount(() => {
  document.removeEventListener('mouseup', onMouseUp)
  window.removeEventListener('scroll', onScroll, true)
  window.removeEventListener('keydown', onKeyDown)
})
</script>

<template>
  <Teleport to="body">
    <div v-if="visible" class="word-collect-bar" :style="toolbarStyle" @mousedown.prevent>
      <span class="pick-word" :title="pickedWord">{{ pickedWord }}</span>
      <button type="button" class="pick-add" :disabled="saving" @click="collect">
        <el-icon><Plus /></el-icon>
        {{ saving ? '加入中…' : '加入生词本' }}
      </button>
      <button type="button" class="pick-close" title="关闭" @click="hide()">
        <el-icon><Close /></el-icon>
      </button>
    </div>
  </Teleport>
</template>

<style scoped>
.word-collect-bar {
  position: fixed;
  z-index: 100;
  display: flex;
  align-items: center;
  gap: 6px;
  width: 236px;
  max-width: calc(100vw - 24px);
  padding: 4px 4px 4px 10px;
  border: 1px solid rgb(255 255 255 / 10%);
  border-radius: 9px;
  background: #1b2e23;
  box-shadow: 0 12px 30px rgb(20 36 27 / 28%);
  /* 不做入场动画：定位依赖 translateX(-50%)，transform 动画会把它顶偏。 */
}

.pick-word {
  min-width: 0;
  flex: 1;
  overflow: hidden;
  color: #e9f2ec;
  font-family: var(--font-mono);
  font-size: 12px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pick-add {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 4px;
  padding: 6px 9px;
  border: 0;
  border-radius: 6px;
  background: var(--green);
  color: #fff;
  font-size: 12px;
  cursor: pointer;
  white-space: nowrap;
}

.pick-add:hover {
  background: var(--green-2);
}

.pick-add:disabled {
  cursor: progress;
  opacity: 0.7;
}

.pick-close {
  display: grid;
  place-items: center;
  flex: 0 0 auto;
  padding: 5px 4px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: rgb(233 242 236 / 50%);
  cursor: pointer;
}

.pick-close:hover {
  background: rgb(255 255 255 / 10%);
}

@media (max-width: 900px) {
  .word-collect-bar {
    top: auto !important;
    bottom: 18px;
    left: 50% !important;
    transform: translateX(-50%) !important;
  }
}
</style>
