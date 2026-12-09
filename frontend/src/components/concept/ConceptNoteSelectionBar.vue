<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { Close, Notebook } from '@element-plus/icons-vue'
import { BLOCK_SELECTOR, normalizeForMatch } from '@/utils/textMatch'

/**
 * 讲义正文里选中一段话后弹出的「记笔记」浮动条。
 * 只处理同一段内的选区：高亮/定位按单个块匹配，跨段选择无法稳定锚定，
 * 所以这里直接不弹条。行内代码和代码块也不收，避免标记破坏代码排版。
 */
const props = defineProps<{
  /** 讲义正文容器；选区落在它外面时收起。 */
  root: HTMLElement | null
}>()

const emit = defineEmits<{
  pick: [
    payload: {
      selectedText: string
      contextText: string
      headingId: string | null
      headingText: string | null
      blockIndex: number | null
    },
  ]
}>()

const TOOLBAR_WIDTH = 116
const MAX_SELECTED_TEXT = 800
const MAX_CONTEXT_TEXT = 1200
const MAX_HEADING_TEXT = 240

const barEl = ref<HTMLElement | null>(null)
const pickedText = ref('')
const selectionRect = ref<DOMRect | null>(null)
const visible = computed(() => Boolean(pickedText.value && selectionRect.value))
let currentRange: Range | null = null
let pending: {
  selectedText: string
  contextText: string
  headingId: string | null
  headingText: string | null
  blockIndex: number | null
} | null = null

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
    top: `${above ? rect.top - 46 : rect.bottom + 10}px`,
    transform: 'translateX(-50%)',
  }
})

function blockFor(node: Node): HTMLElement | null {
  const element = node instanceof Element ? node : node.parentElement
  const block = element?.closest(BLOCK_SELECTOR) as HTMLElement | null
  return block && props.root?.contains(block) ? block : null
}

/** 代码内的选区不弹条：高亮器会跳过 code/pre，收了也无法稳定标出来。 */
function inCode(node: Node): boolean {
  const element = node instanceof Element ? node : node.parentElement
  return Boolean(element?.closest('pre, code'))
}

/** 选区最近的已渲染标题；h1 没有 anchor id 时只存标题文本。 */
function headingFor(rect: DOMRect): HTMLElement | null {
  if (!props.root) return null
  let found: HTMLElement | null = null
  for (const element of Array.from(props.root.querySelectorAll('h1, h2, h3, h4, h5, h6'))) {
    if (element.getBoundingClientRect().top <= rect.top + 4) {
      found = element as HTMLElement
    } else {
      break
    }
  }
  return found
}

function hide(clearSelection = false) {
  pickedText.value = ''
  selectionRect.value = null
  currentRange = null
  pending = null
  if (clearSelection) window.getSelection()?.removeAllRanges()
}

function onMouseUp(event: MouseEvent) {
  // 点在浮动条上时不要重算选区，否则按钮的 click 会先丢失。
  if (barEl.value?.contains(event.target as Node)) return

  const selection = window.getSelection()
  const raw = selection?.toString().trim() ?? ''
  if (!selection || selection.rangeCount === 0 || !raw || !props.root) {
    hide()
    return
  }
  const range = selection.getRangeAt(0)
  if (!props.root.contains(range.commonAncestorContainer)) {
    hide()
    return
  }

  const startBlock = blockFor(range.startContainer)
  const endBlock = blockFor(range.endContainer)
  if (!startBlock || startBlock !== endBlock) {
    hide()
    return
  }
  if (inCode(range.startContainer) || inCode(range.endContainer)) {
    hide()
    return
  }

  const selectedText = normalizeForMatch(raw)
  if (!selectedText) {
    hide()
    return
  }
  const rect = range.getBoundingClientRect()
  if (rect.width <= 0 && rect.height <= 0) {
    hide()
    return
  }

  const heading = headingFor(rect)
  const blocks = Array.from(props.root.querySelectorAll(BLOCK_SELECTOR))
  const blockIndex = blocks.indexOf(startBlock)
  const headingText = normalizeForMatch(heading?.textContent ?? '')
  pending = {
    selectedText: selectedText.slice(0, MAX_SELECTED_TEXT),
    contextText: normalizeForMatch(startBlock.textContent ?? '').slice(0, MAX_CONTEXT_TEXT),
    headingId: heading?.id?.trim() || null,
    headingText: headingText ? headingText.slice(0, MAX_HEADING_TEXT) : null,
    blockIndex: blockIndex >= 0 ? blockIndex : null,
  }
  pickedText.value = pending.selectedText
  currentRange = range
  selectionRect.value = rect
}

/** 滚动（含页面与正文容器）时跟着选区走；滚出视口就收起。 */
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

/** 点到浮动条和正文以外的区域时收起，避免浮条悬空。 */
function onPointerDown(event: PointerEvent) {
  const target = event.target as Node
  if (barEl.value?.contains(target)) return
  if (props.root?.contains(target)) return
  hide()
}

function pick() {
  if (!pending) return
  emit('pick', pending)
  hide(true)
}

onMounted(() => {
  document.addEventListener('mouseup', onMouseUp)
  document.addEventListener('pointerdown', onPointerDown)
  window.addEventListener('scroll', onScroll, true)
  window.addEventListener('keydown', onKeyDown)
})

onBeforeUnmount(() => {
  document.removeEventListener('mouseup', onMouseUp)
  document.removeEventListener('pointerdown', onPointerDown)
  window.removeEventListener('scroll', onScroll, true)
  window.removeEventListener('keydown', onKeyDown)
})
</script>

<template>
  <Teleport to="body">
    <div
      v-if="visible"
      ref="barEl"
      class="concept-note-bar"
      :style="toolbarStyle"
      @mousedown.prevent
    >
      <button type="button" class="pick-action" @click="pick">
        <el-icon><Notebook /></el-icon>
        记笔记
      </button>
      <button type="button" class="pick-close" title="关闭" @click="hide(true)">
        <el-icon><Close /></el-icon>
      </button>
    </div>
  </Teleport>
</template>

<style scoped>
.concept-note-bar {
  position: fixed;
  z-index: 100;
  display: flex;
  align-items: center;
  gap: 4px;
  width: 116px;
  max-width: calc(100vw - 24px);
  padding: 4px;
  border: 1px solid rgb(255 255 255 / 10%);
  border-radius: 9px;
  background: #1b2e23;
  box-shadow: 0 12px 30px rgb(20 36 27 / 28%);
  /* 不做入场动画：定位依赖 translateX(-50%)，transform 动画会把它顶偏。 */
}

.pick-action {
  display: flex;
  flex: 1;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 6px 8px;
  border: 0;
  border-radius: 6px;
  background: var(--green);
  color: #fff;
  font-size: 12px;
  cursor: pointer;
  white-space: nowrap;
}

.pick-action:hover {
  background: var(--green-2);
}

.pick-close {
  display: grid;
  place-items: center;
  flex: 0 0 auto;
  padding: 6px 4px;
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
  .concept-note-bar {
    top: auto !important;
    bottom: 18px;
    left: 50% !important;
    transform: translateX(-50%) !important;
  }
}
</style>
