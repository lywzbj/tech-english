import { getAccessToken, http } from './http'
import type {
  AiExplainResponse,
  AiStatus,
  AttemptsResponse,
  AuthResponse,
  BossDrawResponse,
  ConceptDirectoryCreateRequest,
  ConceptExerciseAnswerItem,
  ConceptExerciseAttemptDetail,
  ConceptExerciseAttemptHistory,
  ConceptExerciseDifficultyCode,
  ConceptExerciseNote,
  ConceptExerciseNoteCreateRequest,
  ConceptExerciseSaveDraftRequest,
  ConceptExerciseSaveDraftResponse,
  ConceptExerciseSetDetail,
  ConceptExerciseSetup,
  ConceptExerciseSubmitResponse,
  ConceptNodeCreateRequest,
  ConceptNodeDetail,
  ConceptNodeUpdateRequest,
  ConceptNote,
  ConceptNoteCreateRequest,
  ConceptNoteUpdateRequest,
  ConceptStudyRecordResponse,
  ConceptTree,
  Dashboard,
  DictionaryEntry,
  DictionarySuggestResponse,
  DictionaryTag,
  DictionaryTagAssignRequest,
  ExamAnswerItem,
  ExamDraftItem,
  ExamEditableQuestion,
  ExamMode,
  ExamProgressRequest,
  ExamQuestionContent,
  ExamImportDraft,
  ExamPaperDetail,
  ExamPaperPage,
  ExamPaperRequest,
  ExamPaperSummary,
  ExamSaveResponse,
  ExamStartResponse,
  ExamSubmitResponse,
  ExamTagOption,
  DueVocabResponse,
  GrammarLesson,
  GrammarPath,
  GrammarGenerateResponse,
  GrammarTree,
  GrammarTreeNode,
  MeResponse,
  NoteCreateRequest,
  NoteSaveResponse,
  PreviewContent,
  PreviewGenerateResponse,
  PreviewGrammar,
  PreviewStateResponse,
  PreviewWord,
  ProfileUpdateRequest,
  QuizGenerateResponse,
  QuizListResponse,
  QuizSubmitResponse,
  ReadingArticleDetail,
  ReadingCompleteResponse,
  ReadingListResponse,
  ReadingNote,
  ReadingTag,
  ReviewResponse,
  SearchResponse,
  SetupStatus,
  Task,
  TodayPlan,
  TopicCreateRequest,
  VectorStatus,
  VocabCard,
  VocabJudgeResponse,
  VocabLookup,
  VocabReviewQueueResponse,
  VocabScanResponse,
  VocabularyAddRequest,
  VocabularyBatchItem,
  VocabularyBatchResponse,
  VocabularyListResponse,
  WeekPlan,
  WordFormAnswerResponse,
  WordFormOverview,
  WordFormSessionDetail,
  WordFormSessionResult,
  WordFormStartRequest,
  WordFormStartResponse,
} from '@/types/api'

export const authApi = {
  setupStatus: () => http.get<SetupStatus>('/setup/status').then((r) => r.data),
  setup: (body: { email: string; password: string; displayName: string }) =>
    http.post<AuthResponse>('/setup', body).then((r) => r.data),
  register: (body: { email: string; password: string; displayName: string }) =>
    http.post<AuthResponse>('/auth/register', body).then((r) => r.data),
  login: (body: { email: string; password: string }) =>
    http.post<AuthResponse>('/auth/login', body).then((r) => r.data),
  refresh: () => http.post<AuthResponse>('/auth/refresh').then((r) => r.data),
  logout: () => http.post('/auth/logout').then(() => undefined),
  me: () => http.get<MeResponse>('/me').then((r) => r.data),
  updateProfile: (body: ProfileUpdateRequest) =>
    http.put<MeResponse>('/me/profile', body).then((r) => r.data),
}

export const conceptApi = {
  tree: () => http.get<ConceptTree>('/concepts/tree').then((r) => r.data),
  node: (id: number) => http.get<ConceptNodeDetail>(`/concepts/nodes/${id}`).then((r) => r.data),
  /** 打开讲义时记录一次学习，推进艾宾浩斯复习计划。 */
  study: (id: number) =>
    http.post<ConceptStudyRecordResponse>(`/concepts/nodes/${id}/study`).then((r) => r.data),
  createDirectory: (body: ConceptDirectoryCreateRequest) =>
    http.post<ConceptNodeDetail>('/concepts/directories', body).then((r) => r.data),
  createNode: (body: ConceptNodeCreateRequest) =>
    http.post<ConceptNodeDetail>('/concepts/nodes', body).then((r) => r.data),
  updateNode: (id: number, body: ConceptNodeUpdateRequest) =>
    http.put<ConceptNodeDetail>(`/concepts/nodes/${id}`, body).then((r) => r.data),
  removeNode: (id: number) => http.delete(`/concepts/nodes/${id}`).then(() => undefined),
}

export const conceptNoteApi = {
  list: (nodeId: number) =>
    http
      .get<{ notes: ConceptNote[] }>(`/concepts/nodes/${nodeId}/notes`)
      .then((r) => r.data.notes),
  create: (nodeId: number, body: ConceptNoteCreateRequest) =>
    http.post<ConceptNote>(`/concepts/nodes/${nodeId}/notes`, body).then((r) => r.data),
  update: (noteId: number, body: ConceptNoteUpdateRequest) =>
    http.put<ConceptNote>(`/concepts/notes/${noteId}`, body).then((r) => r.data),
  remove: (noteId: number) => http.delete(`/concepts/notes/${noteId}`).then(() => undefined),
}

export const conceptExerciseApi = {
  /** 难度元数据 + 当前用户在该知识点下已生成的套卷。 */
  setup: (nodeId: number) =>
    http.get<ConceptExerciseSetup>(`/concepts/nodes/${nodeId}/exercises`).then((r) => r.data),
  /** 同步出题可能持续 1–3 分钟，超时给足 5 分钟。 */
  generate: (nodeId: number, difficulty: ConceptExerciseDifficultyCode) =>
    http
      .post<ConceptExerciseSetDetail>(
        `/concepts/nodes/${nodeId}/exercises`,
        { difficulty },
        { timeout: 300_000 },
      )
      .then((r) => r.data),
  /** 要点记忆练习：题量 10–30，生成选择题、填空题、造句题混合套卷。 */
  generateMemory: (nodeId: number, questionCount: number) =>
    http
      .post<ConceptExerciseSetDetail>(
        `/concepts/nodes/${nodeId}/memory-practice`,
        { questionCount },
        { timeout: 300_000 },
      )
      .then((r) => r.data),
  detail: (setId: number) =>
    http.get<ConceptExerciseSetDetail>(`/concepts/exercises/${setId}`).then((r) => r.data),
  /** 造句/改写由 AI 判分，超时放宽。 */
  submit: (setId: number, answers: ConceptExerciseAnswerItem[]) =>
    http
      .post<ConceptExerciseSubmitResponse>(
        `/concepts/exercises/${setId}/attempts`,
        { answers },
        { timeout: 180_000 },
      )
      .then((r) => r.data),
  /** 未交卷作答自动保存；交卷成功后由后端清空。 */
  saveDraft: (setId: number, body: ConceptExerciseSaveDraftRequest) =>
    http
      .put<ConceptExerciseSaveDraftResponse>(`/concepts/exercises/${setId}/draft`, body)
      .then((r) => r.data),
  /**
   * 离开页面的兜底保存：用 keepalive fetch 发送，关闭标签页也能尽量落盘。
   * 直接走 fetch 是因为需要带内存里的 Authorization 头。
   */
  saveDraftKeepalive: (setId: number, body: ConceptExerciseSaveDraftRequest) => {
    const token = getAccessToken()
    const headers: Record<string, string> = { 'Content-Type': 'application/json' }
    if (token) headers.Authorization = `Bearer ${token}`
    void fetch(`/api/v1/concepts/exercises/${setId}/draft`, {
      method: 'PUT',
      keepalive: true,
      credentials: 'same-origin',
      headers,
      body: JSON.stringify(body),
    }).catch(() => undefined)
  },
  /** 某套练习的历次交卷记录（新→旧）。 */
  history: (setId: number) =>
    http
      .get<ConceptExerciseAttemptHistory>(`/concepts/exercises/${setId}/attempts`)
      .then((r) => r.data),
  /** 某一次交卷的逐题回顾快照。 */
  attempt: (setId: number, attemptId: number) =>
    http
      .get<ConceptExerciseAttemptDetail>(`/concepts/exercises/${setId}/attempts/${attemptId}`)
      .then((r) => r.data),
  /** 当前用户在这份做题记录上写的题目笔记。 */
  notes: (setId: number, attemptId: number) =>
    http
      .get<{ notes: ConceptExerciseNote[] }>(
        `/concepts/exercises/${setId}/attempts/${attemptId}/notes`,
      )
      .then((r) => r.data.notes),
  createNote: (setId: number, attemptId: number, body: ConceptExerciseNoteCreateRequest) =>
    http
      .post<ConceptExerciseNote>(
        `/concepts/exercises/${setId}/attempts/${attemptId}/notes`,
        body,
      )
      .then((r) => r.data),
  updateNote: (noteId: number, content: string) =>
    http
      .put<ConceptExerciseNote>(`/concepts/exercise-notes/${noteId}`, { content })
      .then((r) => r.data),
  removeNote: (noteId: number) =>
    http.delete(`/concepts/exercise-notes/${noteId}`).then(() => undefined),
}

export const grammarApi = {
  path: () => http.get<GrammarPath>('/grammar/path').then((r) => r.data),
  lesson: (slug: string) =>
    http.get<GrammarLesson>(`/grammar/topics/${encodeURIComponent(slug)}`).then((r) => r.data),
  generate: (slug: string) =>
    http
      .post<GrammarGenerateResponse>(`/grammar/topics/${encodeURIComponent(slug)}/generate`, null, {
        timeout: 120_000,
      })
      .then((r) => r.data),
  submit: (slug: string, mode: 'PRACTICE' | 'BOSS', answers: { exerciseId: string; answer: string }[]) =>
    http
      .post<AttemptsResponse>(`/grammar/topics/${encodeURIComponent(slug)}/attempts`, { mode, answers })
      .then((r) => r.data),
  bossDraw: (slug: string) =>
    http
      .get<BossDrawResponse>(`/grammar/topics/${encodeURIComponent(slug)}/boss`)
      .then((r) => r.data),
  tree: () => http.get<GrammarTree>('/grammar/tree').then((r) => r.data),
  createTopic: (body: TopicCreateRequest) =>
    http.post<GrammarTreeNode>('/grammar/topics', body).then((r) => r.data),
}

export const examsApi = {
  tags: () => http.get<ExamTagOption[]>('/exams/tags').then((r) => r.data),
  /** 分页获取当前用户的试卷；page 从 0 开始。 */
  list: (params?: { page?: number; size?: number }) =>
    http.get<ExamPaperPage>('/exams', { params }).then((r) => r.data),
  create: (body: ExamPaperRequest) =>
    http.post<ExamPaperSummary>('/exams', body).then((r) => r.data),
  detail: (id: number) => http.get<ExamPaperDetail>(`/exams/${id}`).then((r) => r.data),
  update: (id: number, body: ExamPaperRequest) =>
    http.put<ExamPaperSummary>(`/exams/${id}`, body).then((r) => r.data),
  remove: (id: number) => http.delete(`/exams/${id}`).then(() => undefined),
  removeMany: (ids: number[]) =>
    http.post<{ deleted: number }>('/exams/batch-delete', { ids }).then((r) => r.data),
  removeQuestion: (id: number, questionId: number) =>
    http.delete<ExamPaperDetail>(`/exams/${id}/questions/${questionId}`).then((r) => r.data),
  editableQuestion: (id: number, questionId: number) =>
    http
      .get<ExamEditableQuestion>(`/exams/${id}/questions/${questionId}`)
      .then((r) => r.data),
  updateQuestion: (id: number, questionId: number, body: ExamQuestionContent) =>
    http
      .put<ExamPaperDetail>(`/exams/${id}/questions/${questionId}`, body, { timeout: 60_000 })
      .then((r) => r.data),
  /** Word / Markdown 文件 → AI 抽题：多段调用模型，超时给足 5 分钟。 */
  importFile: (id: number, file: File) => {
    const form = new FormData()
    form.append('file', file)
    return http
      .post<ExamImportDraft>(`/exams/${id}/import-file`, form, { timeout: 300_000 })
      .then((r) => r.data)
  },
  /** 在线编写的 Markdown → AI 抽题（同样只返回草稿）。 */
  importMarkdown: (id: number, markdown: string) =>
    http
      .post<ExamImportDraft>(`/exams/${id}/import-markdown`, { markdown }, { timeout: 300_000 })
      .then((r) => r.data),
  /** 下载后端生成的 Excel 题目导入模板。 */
  downloadExcelTemplate: () =>
    http
      .get<Blob>('/exams/import-template', { responseType: 'blob', timeout: 60_000 })
      .then((r) => r.data),
  /** Excel 直接解析为题目草稿（不调用 AI）；有校验错误时以 400 + errors 返回。 */
  importExcel: (id: number, file: File) => {
    const form = new FormData()
    form.append('file', file)
    return http
      .post<ExamImportDraft>(`/exams/${id}/import-excel`, form, { timeout: 120_000 })
      .then((r) => r.data)
  },
  saveQuestions: (id: number, questions: ExamDraftItem[]) =>
    http
      .post<ExamSaveResponse>(`/exams/${id}/questions`, { questions }, { timeout: 60_000 })
      .then((r) => r.data),
  start: (id: number, mode: ExamMode) =>
    http
      .post<ExamStartResponse>(`/exams/${id}/start`, null, { params: { mode } })
      .then((r) => r.data),
  /** 练习模式保存作答进度与当前题号，下次可续做。 */
  saveProgress: (attemptId: number, body: ExamProgressRequest) =>
    http.put<void>(`/exams/attempts/${attemptId}/progress`, body).then(() => undefined),
  /** 考试模式中途返回：放弃本次作答且不保留快照。 */
  abandonAttempt: (attemptId: number) =>
    http.post<void>(`/exams/attempts/${attemptId}/abandon`).then(() => undefined),
  /** 提交后主观题由 AI 评分，超时同样放宽。 */
  submit: (attemptId: number, answers: ExamAnswerItem[]) =>
    http
      .post<ExamSubmitResponse>(`/exams/attempts/${attemptId}/submit`, { answers }, { timeout: 180_000 })
      .then((r) => r.data),
  attemptDetail: (attemptId: number) =>
    http.get<ExamSubmitResponse>(`/exams/attempts/${attemptId}`).then((r) => r.data),
}

export const vocabularyApi = {
  due: (limit = 20) =>
    http.get<DueVocabResponse>('/vocabulary/due', { params: { limit } }).then((r) => r.data),
  /** PC 复习队列：已到期 + 24 小时内即将遗忘的单词。 */
  reviewQueue: (limit = 20) =>
    http
      .get<VocabReviewQueueResponse>('/vocabulary/review-queue', { params: { limit } })
      .then((r) => r.data),
  list: () => http.get<VocabularyListResponse>('/vocabulary').then((r) => r.data),
  add: (payload: VocabularyAddRequest) =>
    http.post<VocabCard>('/vocabulary', payload).then((r) => r.data),
  review: (userVocabId: number, rating: number) =>
    http
      .post<ReviewResponse>(`/vocabulary/${userVocabId}/review`, { rating })
      .then((r) => r.data),
  lookup: (word: string) =>
    http.get<VocabLookup>('/vocabulary/lookup', { params: { word } }).then((r) => r.data),
  batchAdd: (items: VocabularyBatchItem[]) =>
    http
      .post<VocabularyBatchResponse>('/vocabulary/batch', { items })
      .then((r) => r.data),
}

export const readingApi = {
  list: (type?: string) =>
    http
      .get<ReadingListResponse>('/reading/articles', { params: type ? { type } : undefined })
      .then((r) => r.data),
  detail: (id: number) =>
    http.get<ReadingArticleDetail>(`/reading/articles/${id}`).then((r) => r.data),
  importText: (body: {
    title: string
    subtitle?: string
    contentMd: string
    sourceUrl?: string
    sourceType?: string
    tagId?: number | null
  }) => http.post<ReadingArticleDetail>('/reading/import', body).then((r) => r.data),
  importUrl: (body: { url: string; title?: string; tagId?: number | null }) =>
    http.post<ReadingArticleDetail>('/reading/import-url', body).then((r) => r.data),
  update: (
    id: number,
    body: {
      title: string
      subtitle?: string
      contentMd: string
      sourceUrl?: string
      tagId?: number | null
    },
  ) => http.put<ReadingArticleDetail>(`/reading/articles/${id}`, body).then((r) => r.data),
  remove: (id: number) => http.delete(`/reading/articles/${id}`).then(() => undefined),
  complete: (id: number, body: { minutes: number; answers: { questionId: number; answer: string }[] }) =>
    http
      .post<ReadingCompleteResponse>(`/reading/articles/${id}/complete`, body)
      .then((r) => r.data),
  saveProgress: (id: number, scrollPercent: number) =>
    http.post(`/reading/articles/${id}/progress`, { scrollPercent }),
  vocabScan: (id: number, knownWords: string[]) =>
    http
      .post<VocabScanResponse>(`/reading/articles/${id}/vocab-scan`, { knownWords })
      .then((r) => r.data),
  previewState: (id: number) =>
    http.get<PreviewStateResponse>(`/reading/articles/${id}/preview`).then((r) => r.data),
  previewGenerate: (id: number) =>
    http.post<PreviewGenerateResponse>(`/reading/articles/${id}/preview/generate`).then((r) => r.data),
  previewSave: (
    id: number,
    body: {
      words: PreviewWord[]
      grammar: PreviewGrammar[]
      promptVersion?: string
      provider?: string
      model?: string
    },
  ) => http.put<PreviewContent>(`/reading/articles/${id}/preview`, body).then((r) => r.data),
  quizGenerate: (
    id: number,
    body: { difficulty: string; sectionTitle?: string; sectionText?: string },
  ) =>
    http.post<QuizGenerateResponse>(`/reading/articles/${id}/quiz/generate`, body).then((r) => r.data),
  quizList: (id: number) =>
    http.get<QuizListResponse>(`/reading/articles/${id}/quiz`).then((r) => r.data),
  quizSubmit: (setId: number, body: { answers: { questionId: number; answer: string }[] }) =>
    http.post<QuizSubmitResponse>(`/reading/quiz/sets/${setId}/submit`, body).then((r) => r.data),
  notes: (id: number) =>
    http
      .get<{ notes: ReadingNote[] }>(`/reading/articles/${id}/notes`)
      .then((r) => r.data.notes),
  createNote: (id: number, body: NoteCreateRequest) =>
    http.post<NoteSaveResponse>(`/reading/articles/${id}/notes`, body).then((r) => r.data),
  deleteNote: (noteId: number) => http.delete(`/reading/notes/${noteId}`).then(() => undefined),
  explainNote: (noteId: number) =>
    http.post<NoteSaveResponse>(`/reading/notes/${noteId}/explain`, null).then((r) => r.data),
  linkGrammarTopic: (noteId: number, grammarTopicId: number) =>
    http
      .put<ReadingNote>(`/reading/notes/${noteId}/grammar-topic`, { grammarTopicId })
      .then((r) => r.data),
  tags: () => http.get<ReadingTag[]>('/reading/tags').then((r) => r.data),
  createTag: (body: { name: string; sortOrder?: number }) =>
    http.post<ReadingTag>('/reading/tags', body).then((r) => r.data),
  updateTag: (id: number, body: { name: string; sortOrder?: number }) =>
    http.put<ReadingTag>(`/reading/tags/${id}`, body).then((r) => r.data),
  setTagStatus: (id: number, enabled: boolean) =>
    http.put<ReadingTag>(`/reading/tags/${id}/status`, { enabled }).then((r) => r.data),
}

export const planApi = {
  today: () => http.get<TodayPlan>('/plan/today').then((r) => r.data),
  week: () => http.get<WeekPlan>('/plan/week').then((r) => r.data),
  completeTask: (id: number) =>
    http.post<Task>(`/plan/tasks/${id}/complete`).then((r) => r.data),
}

export const dashboardApi = {
  get: () => http.get<Dashboard>('/dashboard').then((r) => r.data),
}

export const aiApi = {
  status: () => http.get<AiStatus>('/ai/status').then((r) => r.data),
  explain: (body: { text: string; context?: string; mode?: string }) =>
    http.post<AiExplainResponse>('/ai/explain', body).then((r) => r.data),
  judgeGuess: (body: { word: string; guess: string; context?: string }) =>
    http.post<VocabJudgeResponse>('/ai/judge-guess', body).then((r) => r.data),
}

export const dictionaryApi = {
  /** 词头前缀联想；输入变化时调用，limit 由后端再做一次上限约束。 */
  suggest: (q: string, limit = 10) =>
    http
      .get<DictionarySuggestResponse>('/dictionary/suggest', { params: { q, limit } })
      .then((r) => r.data),
  /** 词条详情（旧链接按离线 id 查询）。 */
  word: (id: number) =>
    http.get<DictionaryEntry>(`/dictionary/words/${id}`).then((r) => r.data),
  /** 按词头精确查询；默认走在线词典，断网自动回退离线词库。 */
  lookup: (word: string) =>
    http
      .get<DictionaryEntry>('/dictionary/lookup', { params: { word } })
      .then((r) => r.data),
  /** 全局标签列表，供下拉选项；每个标签带已关联词数。 */
  tags: () => http.get<DictionaryTag[]>('/dictionary/tags').then((r) => r.data),
  /** 一个单词当前的标签。 */
  wordTags: (id: number) =>
    http.get<DictionaryTag[]>(`/dictionary/words/${id}/tags`).then((r) => r.data),
  /** 整组覆盖一个单词的标签；名字不存在时后端自动创建。 */
  assignWordTags: (id: number, tags: string[], word?: string) =>
    http
      .put<DictionaryTag[]>(`/dictionary/words/${id}/tags`, {
        tags,
        ...(word ? { word } : {}),
      } satisfies DictionaryTagAssignRequest)
      .then((r) => r.data),
}

export const searchApi = {
  query: (q: string, limit = 8) =>
    http.get<SearchResponse>('/search', { params: { q, limit } }).then((r) => r.data),
  status: () => http.get<VectorStatus>('/search/status').then((r) => r.data),
}

export const wordFormApi = {
  overview: (level?: number | null) =>
    http
      .get<WordFormOverview>('/word-forms/overview', {
        params: level == null ? {} : { level },
      })
      .then((r) => r.data),
  start: (body: WordFormStartRequest) =>
    http.post<WordFormStartResponse>('/word-forms/sessions', body).then((r) => r.data),
  session: (sessionId: number) =>
    http.get<WordFormSessionDetail>(`/word-forms/sessions/${sessionId}`).then((r) => r.data),
  answer: (sessionId: number, itemId: number, answer: string) =>
    http
      .post<WordFormAnswerResponse>(`/word-forms/sessions/${sessionId}/answers`, {
        itemId,
        answer,
      })
      .then((r) => r.data),
  finish: (sessionId: number) =>
    http.post<WordFormSessionResult>(`/word-forms/sessions/${sessionId}/finish`).then((r) => r.data),
}
