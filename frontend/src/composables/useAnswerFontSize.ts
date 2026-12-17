import { ref } from 'vue'

export const ANSWER_FONT_STORAGE_KEY = 'tech-english-answer-font-size'
export const MIN_ANSWER_FONT_SIZE = 14
export const MAX_ANSWER_FONT_SIZE = 24
export const DEFAULT_ANSWER_FONT_SIZE = 17

function clampSize(value: number): number {
  if (!Number.isFinite(value)) return DEFAULT_ANSWER_FONT_SIZE
  return Math.min(MAX_ANSWER_FONT_SIZE, Math.max(MIN_ANSWER_FONT_SIZE, Math.round(value)))
}

function readStored(): number {
  try {
    const saved = localStorage.getItem(ANSWER_FONT_STORAGE_KEY)
    if (saved != null && saved.trim() !== '') {
      const parsed = Number(saved)
      if (Number.isFinite(parsed)) return clampSize(parsed)
    }
  } catch {
    // Private-mode browsers can throw on localStorage access; fall back to default.
  }
  return DEFAULT_ANSWER_FONT_SIZE
}

/** Exposes the chosen answer-area font size as `--answer-font-size` on <html>. */
function apply(size: number) {
  document.documentElement.style.setProperty('--answer-font-size', `${size}px`)
}

const current = ref<number>(readStored())

export function useAnswerFontSize() {
  function setSize(value: number) {
    const next = clampSize(value)
    current.value = next
    try {
      localStorage.setItem(ANSWER_FONT_STORAGE_KEY, String(next))
    } catch {
      // Persistence is best-effort; the in-session change still works.
    }
    apply(next)
  }

  function reset() {
    setSize(DEFAULT_ANSWER_FONT_SIZE)
  }

  return { size: current, setSize, reset }
}

/** Called from main.ts before mount so the first painted frame already uses the saved size. */
export function initAnswerFontSize() {
  apply(current.value)
}
