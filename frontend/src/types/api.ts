export interface User {
  id: number
  email: string
  displayName: string
}

export interface Profile {
  targetBand: number | null
  examDate: string | null
  dailyMinutes: number
  cefrLevel: string
  techStack: string[]
  interests: string[]
  explanationLanguage: string
  onboardingCompleted: boolean
}

export interface AuthResponse {
  accessToken: string
  expiresInSeconds: number
  user: User
  profile: Profile
}

export interface MeResponse {
  user: User
  profile: Profile
}

export interface SetupStatus {
  needsSetup: boolean
}

export interface ProfileUpdateRequest {
  targetBand?: number | null
  examDate?: string | null
  dailyMinutes?: number
  cefrLevel?: string
  techStack?: string[]
  interests?: string[]
  explanationLanguage?: string
  onboardingCompleted?: boolean
}

export interface GrammarTopic {
  id: number
  slug: string
  title: string
  cefrLevel: string
  summary: string
  status: 'LOCKED' | 'AVAILABLE' | 'IN_PROGRESS' | 'MASTERED'
  mastery: number
  prerequisites: string[]
  locked: boolean
  completed: boolean
  sortOrder: number
  nextReviewAt?: string | null
  /** SEED=内置大纲 / USER=手动新增 / AI_PROPOSED / FROM_READING */
  source?: string
}

export interface BossDrawResponse {
  exercises: GrammarExercise[]
  bossSource: 'AI' | 'SEED'
}

export interface GrammarWorld {
  name: string
  order: number
  topics: GrammarTopic[]
}

export interface GrammarPath {
  worlds: GrammarWorld[]
  overallMastery: number
}

/** 知识树节点：可视化与熟练度着色的数据源 */
export interface GrammarTreeNode {
  id: number
  slug: string
  title: string
  world: string
  worldOrder: number
  sortOrder: number
  cefrLevel: string
  summary: string
  source: 'SEED' | 'USER' | 'AI_PROPOSED' | 'FROM_READING' | string
  status: 'LOCKED' | 'AVAILABLE' | 'IN_PROGRESS' | 'MASTERED'
  mastery: number
  locked: boolean
  completed: boolean
  nextReviewAt?: string | null
  lastPracticedAt?: string | null
  originArticleId?: number | null
  originSentence?: string | null
}

/** upSlug 依赖 downSlug（down 是前置/父节点） */
export interface GrammarTreeEdge {
  upSlug: string
  downSlug: string
  edgeType: string
}

export interface GrammarTree {
  nodes: GrammarTreeNode[]
  edges: GrammarTreeEdge[]
  overallMastery: number
}

/** 手动新增知识点的请求体 */
export interface TopicCreateRequest {
  slug: string
  title: string
  summary: string
  cefrLevel?: string
  world?: string
  prerequisites?: string[]
  contentMd?: string
  /** USER（默认）或 FROM_READING；来自阅读笔记时带文章与句子溯源。 */
  source?: 'USER' | 'FROM_READING'
  originArticleId?: number
  originSentence?: string
}

export interface GrammarExample {
  sentence: string
  translation: string
  note: string
}

export interface GrammarExercise {
  id: string
  type: string
  prompt: string
  options: string[]
  skill?: 'recognize' | 'form' | 'use' | null
  level?: number | null
  source: 'SEED' | 'AI'
  /** Boss paper only: previously answered wrong, pulled back for re-practice. */
  wrongReview?: boolean
}

export interface GrammarPool {
  practiceCount: number
  bossCount: number
  bossSource: 'AI' | 'SEED'
  aiConfigured: boolean
  generationNeeded: boolean
}

export interface GrammarWrongAnswer {
  exerciseId: string
  prompt: string
  yourAnswer: string
  correctAnswer: string
}

export interface GrammarHistory {
  attempts: number
  correct: number
  lastPracticedAt?: string | null
  bossScore?: number | null
  recentWrong: GrammarWrongAnswer[]
}

export interface GrammarLesson {
  topic: GrammarTopic
  contentMd: string
  examples: GrammarExample[]
  practice: GrammarExercise[]
  boss: GrammarExercise[]
  pool: GrammarPool
  history: GrammarHistory
  /** Proficiency signal: mastered, or the practice pool is fully answered correctly —
   *  the UI should take the user straight to the boss instead of the fixed practice set. */
  recommendBoss: boolean
}

export interface AttemptResult {
  exerciseId: string
  prompt: string
  correct: boolean
  yourAnswer: string
  correctAnswer: string
  explanation: string
  optionNotes: Record<string, string>
}

export interface AttemptsResponse {
  mode: 'PRACTICE' | 'BOSS'
  total: number
  correct: number
  score: number
  mastery: number
  bossScore: number
  requiredScore: number
  passed: boolean
  status: string
  unlockedNext: boolean
  nextSlug: string | null
  results: AttemptResult[]
}

export interface GrammarGenerateResponse {
  provider: string
  model: string
  promptVersion: string
  practiceAdded: number
  bossAdded: number
  practiceReady: boolean
  bossReady: boolean
}

export interface VocabCard {
  userVocabId: number
  vocabId: number
  lemma: string
  pos: string
  phonetic: string
  definitionEn: string
  definitionZh: string
  exampleEn: string
  exampleZh: string
  contextSentence: string | null
  status: string
  intervalDays: number
  nextReviewAt: string
}

export interface DueVocabResponse {
  dueCount: number
  cards: VocabCard[]
}

export interface VocabularyListResponse {
  total: number
  dueCount: number
  words: VocabCard[]
}

export interface ReviewResponse {
  userVocabId: number
  nextReviewAt: string
  intervalDays: number
  status: string
  remainingDue: number
}

export interface VocabLookup {
  vocabId: number
  lemma: string
  pos: string
  phonetic: string
  definitionEn: string
  definitionZh: string
  exampleEn: string
  exampleZh: string
  category: string
  domain: string
  inDeck: boolean
}

export interface VocabularyAddRequest {
  lemma: string
  contextSentence?: string
  definitionZh?: string
  definitionEn?: string
  pos?: string
}

export interface ReadingTag {
  id: number
  name: string
  sortOrder: number
  enabled: boolean
  articleCount: number
}

export interface ReadingArticleSummary {
  id: number
  title: string
  subtitle: string | null
  sourceType: 'IELTS' | 'TECH' | 'CUSTOM'
  summary: string
  wordCount: number
  cefrLevel: string
  estimatedMinutes: number
  topics: string[]
  sourceUrl: string | null
  read: boolean
  /** Raw resume position 0-100; completion is reported by read, not by this value. */
  scrollPercent: number
  tagId: number | null
  tagName: string
}

export interface ReadingQuestion {
  id: number
  type: 'MCQ' | 'TRUE_FALSE' | 'HEADING' | 'SHORT_ANSWER'
  prompt: string
  options: string[]
}

export interface ReadingArticleDetail {
  article: ReadingArticleSummary
  contentMd: string
  questions: ReadingQuestion[]
  /** 0-100, last saved scroll position for resuming the article. */
  scrollPercent: number
}

export interface ReadingListResponse {
  total: number
  readCount: number
  articles: ReadingArticleSummary[]
}

export interface ReadingCompleteResponse {
  total: number
  correct: number
  score: number
  message: string
}

// ---- 阅读笔记（短语 / 固定搭配 / 句子 / 语法点） ----

export type ReadingNoteType = 'PHRASE' | 'COLLOCATION' | 'SENTENCE' | 'GRAMMAR'

/** AI 解释里的一个条目：语法点 / 固定搭配 / 短语共用。 */
export interface NotePart {
  name: string
  explanation?: string
  example?: string
  cefrLevel?: string
}

export interface NoteGrammar {
  point: string
  summary: string
  cefrLevel?: string
  explanation?: string
}

/** 后端持久化的 ai_json：source 块由服务端注入，其余分区按笔记类型出现。 */
export interface NoteAiPayload {
  source?: { articleId: number; articleTitle: string; selectedText: string }
  translation?: string
  meaning?: string
  structure?: string
  grammarPoints?: NotePart[]
  collocations?: NotePart[]
  phrases?: NotePart[]
  grammar?: NoteGrammar
}

export interface ReadingNote {
  id: number
  noteType: ReadingNoteType
  selectedText: string
  contextText?: string | null
  headingId?: string | null
  headingText?: string | null
  memo?: string | null
  aiJson?: NoteAiPayload | null
  promptVersion?: string | null
  provider?: string | null
  model?: string | null
  grammarTopicId?: number | null
  createdAt: string
}

export interface NoteCreateRequest {
  noteType: ReadingNoteType
  selectedText: string
  contextText?: string
  headingId?: string
  headingText?: string
  memo?: string
}

/** aiGenerated=false 表示笔记已保存但 AI 解释生成失败（可稍后重新生成）。 */
export interface NoteSaveResponse {
  note: ReadingNote
  aiGenerated: boolean
  aiError?: string | null
}

// ---- 阅读理解 AI 自测（抽屉内按小节生成单选题） ----

export type QuizDifficulty = 'EASY' | 'NORMAL' | 'HARD'

export interface QuizQuestion {
  id: number
  prompt: string
  options: string[]
}

/** 一套生成记录；未判分时带题目（恢复作答），已判分只回成绩摘要。 */
export interface QuizSet {
  id: number
  difficulty: QuizDifficulty
  sectionTitle: string | null
  totalCount: number
  submitted: boolean
  correctCount: number | null
  createdAt: string
  submittedAt: string | null
  questions: QuizQuestion[]
}

export interface QuizGenerateResponse {
  provider: string
  model: string
  promptVersion: string
  set: QuizSet
}

export interface QuizListResponse {
  sets: QuizSet[]
}

export interface QuizResultItem {
  questionId: number
  prompt: string
  options: string[]
  yourAnswer: string
  correctAnswer: string
  correct: boolean
  explanation: string
}

export interface QuizSubmitResponse {
  total: number
  correct: number
  score: number
  message: string
  items: QuizResultItem[]
}

export interface Task {
  id: number
  date: string
  type: 'REVIEW' | 'GRAMMAR' | 'READING' | 'WRITING'
  title: string
  description: string | null
  refType: string | null
  refId: number | null
  estimatedMinutes: number
  status: 'PENDING' | 'DONE' | 'SKIPPED'
  sortOrder: number
}

export interface TodayPlan {
  date: string
  totalMinutes: number
  completedMinutes: number
  tasks: Task[]
}

export interface DayPlan {
  date: string
  today: boolean
  totalMinutes: number
  tasks: Task[]
}

export interface WeekPlan {
  days: DayPlan[]
  totalMinutes: number
  completedMinutes: number
}

export interface DashboardStats {
  streakDays: number
  weekMinutes: number
  grammarMastery: number
  dueVocab: number
  totalVocab: number
  masteredVocab: number
  articlesRead: number
  totalArticles: number
  tasksCompleted: number
  tasksTotal: number
}

export interface Skill {
  key: string
  label: string
  value: number
  note: string
}

export interface Dashboard {
  greeting: string
  displayName: string
  targetBand: number | null
  examDate: string | null
  daysToExam: number
  cefrLevel: string
  stats: DashboardStats
  todayTasks: Task[]
  nextTask: Task | null
  skills: Skill[]
}

export interface SearchResult {
  sourceType: string
  sourceId: number
  title: string
  snippet: string
  score: number
}

export interface SearchResponse {
  query: string
  mode: string
  provider: string
  model: string
  dimension: number
  sqliteVec: boolean
  results: SearchResult[]
}

export interface VectorStatus {
  enabled: boolean
  provider: string
  model: string
  dimension: number
  documents: number
  index: string
  configured: boolean
}

export interface AiStatus {
  provider: string
  configured: boolean
  model: string
}

export interface AiGrammarPoint {
  point: string
  detail: string
}

export interface AiVocabHint {
  word: string
  meaning: string
  note: string
}

export interface AiExplainResponse {
  provider: string
  model: string
  translation: string
  explanation: string
  grammarPoints: AiGrammarPoint[]
  vocabulary: AiVocabHint[]
}

export interface PreviewWord {
  word: string
  meaning: string
  note?: string
  where?: string
}

export interface PreviewGrammar {
  structure: string
  where?: string
  risk?: string
  example?: string
}

export interface PreviewContent {
  words: PreviewWord[]
  grammar: PreviewGrammar[]
  promptVersion?: string
  generatedAt?: string
}

export interface PreviewGenerateResponse {
  provider: string
  model: string
  promptVersion: string
  words: PreviewWord[]
  grammar: PreviewGrammar[]
}

export interface PreviewStateResponse {
  exists: boolean
  preview?: PreviewContent
}

/* ---------- 读后生词结算 ---------- */

export type VocabVerdict = 'correct' | 'partial' | 'wrong'

export interface VocabJudgeResponse {
  provider: string
  model: string
  verdict: VocabVerdict
  meaning: string
  reason: string
}

export interface MissedWord {
  word: string
  meaning: string
  reason: string
  sentence: string
}

export interface VocabScanResponse {
  provider: string
  model: string
  words: MissedWord[]
}

export interface VocabularyBatchItem {
  lemma: string
  contextSentence?: string
  definitionZh?: string
  definitionEn?: string
  pos?: string
  origin?: string
  sourceDoc?: string
}

export interface VocabularyBatchItemResult {
  lemma: string
  userVocabId: number
  vocabId: number
  alreadyInDeck: boolean
  status: string
  intervalDays: number
}

export interface VocabularyBatchResponse {
  total: number
  added: number
  alreadyInDeck: number
  results: VocabularyBatchItemResult[]
}

/* ---------- 试卷模块 ---------- */

export interface ExamTagOption {
  value: string
  label: string
}

export interface ExamPaperSummary {
  id: number
  name: string
  tag: string
  tagLabel: string
  durationMinutes: number
  totalScore: number
  questionCount: number
  updatedAt: string
  attemptCount: number
  bestScore: number | null
}

export interface ExamQuestionCard {
  id: number
  questionKey: string
  type: string
  prompt: string
  options: string[]
  score: number
  sortOrder: number
  material?: string | null
  subQuestions?: ExamSubQuestionView[]
}

/** 复合题小题的展示形态(服务端已剥离答案)。options 为空 = 填空型小题。 */
export interface ExamSubQuestionView {
  stem: string
  options: string[]
}

/** 复合题(CLOZE/READING)小题:一篇材料 + 若干小题。 */
export interface ExamSubQuestionDraft {
  stem: string
  options: string[]
  answer: string
  explanation: string
  score: number
}

export interface ExamAttemptSummary {
  id: number
  startedAt: string
  submittedAt: string | null
  status: string
  score: number | null
  totalScore: number
  overtime: boolean
  questionCount: number
}

export interface ExamPaperDetail {
  id: number
  name: string
  tag: string
  tagLabel: string
  durationMinutes: number
  totalScore: number
  createdAt: string
  questions: ExamQuestionCard[]
  attempts: ExamAttemptSummary[]
}

export interface ExamPaperRequest {
  name: string
  tag: string
  durationMinutes: number
}

/** 一道 AI 解析出的草稿题（审核页可编辑，确认后入库）。 */
export interface ExamDraftItem {
  tempId: number | null
  type: string
  prompt: string
  options: string[]
  answer: string
  explanation: string
  score: number
  warnings: string[]
  /** 复合题：共享材料原文。 */
  material?: string
  /** 复合题：小题列表(含答案与分值)，小节总分 = Σ小题分。 */
  subQuestions?: ExamSubQuestionDraft[]
}

export interface ExamImportDraft {
  provider: string
  model: string
  promptVersion: string
  textChars: number
  chunks: number
  questions: ExamDraftItem[]
}

export interface ExamSaveResponse {
  paper: ExamPaperDetail
  added: number
}

export interface ExamStartQuestion {
  id: number
  type: string
  prompt: string
  options: string[]
  score: number
  material?: string | null
  subQuestions?: ExamSubQuestionView[]
}

export interface ExamStartResponse {
  attemptId: number
  paperId: number
  paperName: string
  tagLabel: string
  durationMinutes: number
  totalScore: number
  startedAt: string
  deadline: string
  questions: ExamStartQuestion[]
}

export interface ExamResultItem {
  questionId: number
  type: string
  prompt: string
  options: string[]
  yourAnswer: string
  correctAnswer: string
  correct: boolean | null
  score: number
  maxScore: number
  feedback: string
  explanation: string
  judgedBy: string
  material?: string | null
  subResults?: ExamSubResult[]
}

/** 复合题逐小题判分明细。 */
export interface ExamSubResult {
  stem: string
  options: string[]
  yourAnswer: string
  correctAnswer: string
  correct: boolean
  score: number
  maxScore: number
  explanation: string
}

export interface ExamSubmitResponse {
  attemptId: number
  paperId: number
  paperName: string
  tagLabel: string
  status: string
  score: number
  totalScore: number
  overtime: boolean
  elapsedSeconds: number | null
  submittedAt: string | null
  results: ExamResultItem[]
}
