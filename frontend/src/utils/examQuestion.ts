import { isCompositeType, resolveAnswerMode } from './exam'
import type { ExamAnswerMode, ExamQuestionContent, ExamSubQuestionDraft } from '@/types/api'

export function newSubQuestion(mode: ExamAnswerMode = 'FILL'): ExamSubQuestionDraft {
  return { stem: '', options: [], answer: '', explanation: '', score: 1, answerMode: mode }
}

/** 复合题小节分 = Σ小题分；服务端保存时同样以此重算。 */
export function compositeSubtotal(item: ExamQuestionContent): number {
  return (item.subQuestions ?? []).reduce((sum, sub) => sum + (Number(sub.score) || 0), 0)
}

export function syncCompositeScore(item: ExamQuestionContent) {
  if (isCompositeType(item.type)) item.score = compositeSubtotal(item)
}

/** Ensures the sub-question mode is legal for its parent type. */
export function normalizeSubQuestionForType(item: ExamQuestionContent, sub: ExamSubQuestionDraft) {
  const bank = item.wordBank ?? []
  let mode = resolveAnswerMode(item.type, sub.answerMode, sub.options, bank)
  if (item.type === 'DIALOGUE' && mode !== 'BANK_CHOICE' && mode !== 'FILL') {
    mode = bank.some((word) => word.trim()) && !sub.options.length ? 'BANK_CHOICE' : 'FILL'
  } else if (item.type === 'WORD_FORM') {
    mode = 'FILL'
  } else if (item.type === 'CLOZE' && !['CHOICE', 'FILL'].includes(mode)) {
    mode = sub.options.length ? 'CHOICE' : 'FILL'
  } else if (item.type === 'READING' && !['CHOICE', 'FILL', 'OPEN'].includes(mode)) {
    mode = sub.options.length ? 'CHOICE' : 'FILL'
  }
  sub.answerMode = mode
  if (mode === 'CHOICE') {
    if (!sub.options.length) sub.options = ['', '', '', '']
  } else {
    sub.options = []
  }
}

/** Keeps only the fields meaningful for the newly selected question type. */
export function normalizeQuestionForType(item: ExamQuestionContent) {
  if (item.type === 'MCQ' && item.options.length < 2) {
    item.options = ['', '', '', '']
  }
  if (item.type === 'TRUE_FALSE') {
    item.options = ['TRUE', 'FALSE']
    if (!['TRUE', 'FALSE'].includes(item.answer)) item.answer = 'TRUE'
  }
  if (item.type === 'FILL_BLANK' || item.type === 'WRITING') {
    item.options = []
  }
  if (isCompositeType(item.type)) {
    item.options = []
    item.answer = ''
    if (item.material == null) item.material = ''
    if (!item.wordBank) item.wordBank = []
    if (!item.subQuestions?.length) {
      const defaultMode: ExamAnswerMode = item.type === 'DIALOGUE' ? 'BANK_CHOICE' : 'FILL'
      item.subQuestions = [newSubQuestion(defaultMode)]
    }
    item.subQuestions.forEach((sub) => normalizeSubQuestionForType(item, sub))
    syncCompositeScore(item)
  }
}
