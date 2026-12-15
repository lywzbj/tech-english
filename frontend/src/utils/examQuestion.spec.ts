import { describe, expect, it } from 'vitest'
import { compositeSubtotal, normalizeQuestionForType, syncCompositeScore } from './examQuestion'
import type { ExamQuestionContent } from '@/types/api'

function question(overrides: Partial<ExamQuestionContent> = {}): ExamQuestionContent {
  return {
    type: 'MCQ',
    prompt: 'Question',
    options: ['a', 'b', 'c', 'd'],
    answer: 'a',
    explanation: '',
    score: 2,
    material: '',
    subQuestions: [],
    ...overrides,
  }
}

describe('exam question type helpers', () => {
  it('switches a true/false item to fixed options and a valid answer', () => {
    const item = question({ type: 'MCQ', answer: 'a' })
    item.type = 'TRUE_FALSE'
    normalizeQuestionForType(item)

    expect(item.options).toEqual(['TRUE', 'FALSE'])
    expect(item.answer).toBe('TRUE')
  })

  it('creates a sub-question when switching to a composite type', () => {
    const item = question({ answer: 'a', options: ['a', 'b'] })
    item.type = 'READING'
    normalizeQuestionForType(item)

    expect(item.options).toEqual([])
    expect(item.answer).toBe('')
    expect(item.subQuestions).toHaveLength(1)
    expect(item.score).toBe(1)
  })

  it('recomputes the composite score from sub-questions', () => {
    const item = question({
      type: 'CLOZE',
      subQuestions: [
        { stem: '1', options: [], answer: 'x', explanation: '', score: 1.5 },
        { stem: '2', options: [], answer: 'y', explanation: '', score: 2 },
      ],
    })

    expect(compositeSubtotal(item)).toBe(3.5)
    syncCompositeScore(item)
    expect(item.score).toBe(3.5)
  })
})
