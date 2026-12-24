import { describe, expect, it } from 'vitest'
import { groupByExamType, resolveAnswerMode } from './exam'

interface Item {
  type: string
  correct?: boolean | null
}

describe('groupByExamType', () => {
  it('groups items by type in first-appearance order and keeps original indexes', () => {
    const groups = groupByExamType<Item>([
      { type: 'MCQ' },
      { type: 'FILL_BLANK' },
      { type: 'MCQ' },
    ])

    expect(groups.map((group) => group.type)).toEqual(['MCQ', 'FILL_BLANK'])
    expect(groups[0].label).toBe('单选题')
    expect(groups[0].items.map(({ index }) => index)).toEqual([0, 2])
    expect(groups[1].items).toHaveLength(1)
  })

  it('counts wrong items per type for result grouping', () => {
    const groups = groupByExamType<Item>(
      [
        { type: 'MCQ', correct: true },
        { type: 'MCQ', correct: false },
        { type: 'MCQ', correct: null },
        { type: 'WRITING', correct: false },
      ],
      (item) => item.correct === false,
    )

    expect(groups[0].items).toHaveLength(3)
    expect(groups[0].wrongCount).toBe(1)
    expect(groups[1].wrongCount).toBe(1)
  })
})


describe('resolveAnswerMode', () => {
  it('infers dialogue bank choices and word-form fills', () => {
    expect(resolveAnswerMode('DIALOGUE', null, [], ['How are you?'])).toBe('BANK_CHOICE')
    expect(resolveAnswerMode('DIALOGUE', null, [], [])).toBe('FILL')
    expect(resolveAnswerMode('WORD_FORM', null, [], ['good'])).toBe('FILL')
  })

  it('keeps an explicit reading OPEN mode and defaults legacy rows by shape', () => {
    expect(resolveAnswerMode('READING', 'OPEN', [], [])).toBe('OPEN')
    expect(resolveAnswerMode('READING', null, ['a', 'b'], [])).toBe('CHOICE')
    expect(resolveAnswerMode('CLOZE', null, [], [])).toBe('FILL')
  })
})
