import { isCompositeType } from './exam'
import type { ExamQuestionContent, ExamSubQuestionDraft } from '@/types/api'

export function newSubQuestion(): ExamSubQuestionDraft {
  return { stem: '', options: [], answer: '', explanation: '', score: 1 }
}

/** 复合题小节分 = Σ小题分；服务端保存时同样以此重算。 */
export function compositeSubtotal(item: ExamQuestionContent): number {
  return (item.subQuestions ?? []).reduce((sum, sub) => sum + (Number(sub.score) || 0), 0)
}

export function syncCompositeScore(item: ExamQuestionContent) {
  if (isCompositeType(item.type)) item.score = compositeSubtotal(item)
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
    if (!item.subQuestions?.length) item.subQuestions = [newSubQuestion()]
    syncCompositeScore(item)
  }
}
