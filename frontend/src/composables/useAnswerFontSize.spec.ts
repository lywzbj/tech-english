import { beforeEach, describe, expect, it, vi } from 'vitest'

const STORAGE_KEY = 'tech-english-answer-font-size'

async function loadComposable() {
  vi.resetModules()
  return import('./useAnswerFontSize')
}

describe('useAnswerFontSize', () => {
  beforeEach(() => {
    localStorage.clear()
    document.documentElement.style.removeProperty('--answer-font-size')
  })

  it('defaults to 17px when nothing is stored', async () => {
    const mod = await loadComposable()
    const { size } = mod.useAnswerFontSize()

    expect(size.value).toBe(17)
  })

  it('clamps stored values to the supported range', async () => {
    localStorage.setItem(STORAGE_KEY, '999')
    const mod = await loadComposable()
    const { size } = mod.useAnswerFontSize()

    expect(size.value).toBe(24)
  })

  it('falls back to the default for malformed storage values', async () => {
    localStorage.setItem(STORAGE_KEY, 'not-a-number')
    const mod = await loadComposable()
    const { size } = mod.useAnswerFontSize()

    expect(size.value).toBe(17)
  })

  it('persists changes and writes the CSS variable', async () => {
    const mod = await loadComposable()
    const { size, setSize, reset } = mod.useAnswerFontSize()

    setSize(20)
    expect(size.value).toBe(20)
    expect(localStorage.getItem(STORAGE_KEY)).toBe('20')
    expect(document.documentElement.style.getPropertyValue('--answer-font-size')).toBe('20px')

    setSize(100)
    expect(size.value).toBe(24)

    reset()
    expect(size.value).toBe(17)
    expect(localStorage.getItem(STORAGE_KEY)).toBe('17')
    expect(document.documentElement.style.getPropertyValue('--answer-font-size')).toBe('17px')
  })

  it('applies the stored size on init', async () => {
    localStorage.setItem(STORAGE_KEY, '19')
    const mod = await loadComposable()

    mod.initAnswerFontSize()

    expect(document.documentElement.style.getPropertyValue('--answer-font-size')).toBe('19px')
  })
})
