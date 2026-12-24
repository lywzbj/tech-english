/** 试卷模块共享的小工具：题型中文名、选择类判定、时间格式化。 */

const EXAM_TYPE_LABELS: Record<string, string> = {
  MCQ: '单选题',
  TRUE_FALSE: '判断题',
  FILL_BLANK: '填空题',
  WRITING: '写作题',
  CLOZE: '完形填空',
  READING: '阅读理解',
  DIALOGUE: '补全对话',
  WORD_FORM: '方框选词填空',
  TRANSFORM: '改写题',
  TRANSLATE: '翻译题',
  PRODUCE: '造句题',
  SHORT_ANSWER: '简答题',
  HEADING: '段落匹配',
}

export function examTypeLabel(type: string): string {
  return EXAM_TYPE_LABELS[type] ?? type
}

export interface ExamTypeGroup<T> {
  type: string
  label: string
  /** 保留题目在原列表中的序号，聚合后仍按原题号展示。 */
  items: Array<{ item: T; index: number }>
  wrongCount: number
}

/**
 * 按题型聚合题目/判分结果，分组顺序取题型首次出现的顺序。
 * `isWrong` 用于统计错题数（详情页只看分布时可省略）。
 */
export function groupByExamType<T extends { type: string }>(
  items: T[],
  isWrong: (item: T) => boolean = () => false,
): ExamTypeGroup<T>[] {
  const groups = new Map<string, ExamTypeGroup<T>>()
  items.forEach((item, index) => {
    let group = groups.get(item.type)
    if (!group) {
      group = {
        type: item.type,
        label: examTypeLabel(item.type),
        items: [],
        wrongCount: 0,
      }
      groups.set(item.type, group)
    }
    group.items.push({ item, index })
    if (isWrong(item)) group.wrongCount += 1
  })
  return [...groups.values()]
}

/** 选项即答案的题型走 QuestionChoice 渲染与回顾。 */
export function isChoiceType(type: string): boolean {
  return type === 'MCQ' || type === 'TRUE_FALSE'
}

/** 复合题(一篇材料 + 多个小题)走 QuestionComposite 渲染与回顾。 */
export function isCompositeType(type: string): boolean {
  return type === 'CLOZE' || type === 'READING' || type === 'DIALOGUE' || type === 'WORD_FORM'
}

export type ExamAnswerMode = 'CHOICE' | 'BANK_CHOICE' | 'FILL' | 'OPEN'

const ANSWER_MODES: ExamAnswerMode[] = ['CHOICE', 'BANK_CHOICE', 'FILL', 'OPEN']

/** 旧数据没有 answerMode 时按题型和结构推断，与后端规则一致。 */
export function resolveAnswerMode(
  type: string,
  raw: string | null | undefined,
  options: string[] = [],
  wordBank: string[] = [],
): ExamAnswerMode {
  const explicit = raw?.trim().toUpperCase()
  if (explicit && ANSWER_MODES.includes(explicit as ExamAnswerMode)) {
    return explicit as ExamAnswerMode
  }
  const hasOptions = options.some((option) => option.trim())
  const hasBank = wordBank.some((item) => item.trim())
  if (type === 'DIALOGUE') return hasBank && !hasOptions ? 'BANK_CHOICE' : 'FILL'
  if (type === 'WORD_FORM') return 'FILL'
  return hasOptions ? 'CHOICE' : 'FILL'
}

export function answerModeLabel(mode: string | null | undefined): string {
  switch (mode) {
    case 'CHOICE': return '选择'
    case 'BANK_CHOICE': return '句框选择'
    case 'FILL': return '填空'
    case 'OPEN': return '开放回答'
    default: return ''
  }
}

/** 复合题答案以小题文本数组的 JSON 串提交/存储；全部未答时存空串(与单题一致)。 */
export function encodeCompositeAnswers(values: string[]): string {
  return values.some((value) => value.trim()) ? JSON.stringify(values) : ''
}

/** 解析复合题答案数组；畸形输入退化为「整体作为第一小题答案」。 */
export function decodeCompositeAnswers(answer: string | null | undefined): string[] {
  if (!answer) return []
  try {
    const parsed: unknown = JSON.parse(answer)
    return Array.isArray(parsed) ? parsed.map((value) => String(value ?? '')) : [String(answer)]
  } catch {
    return [answer]
  }
}

/** 倒计时 mm:ss（超过一小时加小时段）。 */
export function fmtClock(totalSeconds: number): string {
  const s = Math.max(0, Math.floor(totalSeconds))
  const h = Math.floor(s / 3600)
  const m = Math.floor((s % 3600) / 60)
  const sec = s % 60
  const mmss = `${String(m).padStart(2, '0')}:${String(sec).padStart(2, '0')}`
  return h > 0 ? `${h}:${mmss}` : mmss
}

/** 用时的人类可读摘要，如 45 分 12 秒。 */
export function fmtElapsed(seconds: number | null | undefined): string {
  if (seconds == null) return '—'
  const m = Math.floor(seconds / 60)
  const s = seconds % 60
  if (m === 0) return `${s} 秒`
  return s === 0 ? `${m} 分钟` : `${m} 分 ${s} 秒`
}
