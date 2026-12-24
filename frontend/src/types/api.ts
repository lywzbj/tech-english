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

/** 全局共享的概念知识树：ROOT 只在迁移中生成，DIRECTORY 无讲义，KNOWLEDGE 有讲义。 */
export type ConceptNodeType = 'ROOT' | 'DIRECTORY' | 'KNOWLEDGE'

export interface ConceptTreeNode {
  id: number
  parentId?: number | null
  nodeType: ConceptNodeType
  name: string
  sortOrder: number
  depth: number
  hasContent: boolean
  children: ConceptTreeNode[]
}

export interface ConceptTree {
  root: ConceptTreeNode
}

export interface ConceptNodeDetail {
  id: number
  parentId?: number | null
  nodeType: ConceptNodeType
  name: string
  summary?: string | null
  contentMd?: string | null
  depth: number
  updatedAt?: string | null
}

export interface ConceptDirectoryCreateRequest {
  parentId?: number | null
  name: string
}

export interface ConceptNodeCreateRequest {
  parentId?: number | null
  name: string
  summary?: string | null
  contentMd: string
}

export interface ConceptNodeUpdateRequest {
  parentId?: number | null
  name: string
  summary?: string | null
  contentMd?: string | null
}

/** 打开讲义后记录的复习状态；同一天重复打开不会重复推进阶段。 */
export interface ConceptStudyRecordResponse {
  conceptNodeId: number
  lastStudiedOn: string
  nextReviewOn: string
  reviewStage: number
  reviewCount: number
  advanced: boolean
}

/** 今日回顾推送原因：昨天学过 / 艾宾浩斯到期（即将遗忘）/ 习题曾错。 */
export type ConceptReviewReason = 'YESTERDAY' | 'EBBINGHAUS' | 'WRONG'

export interface ConceptReviewItem {
  nodeId: number
  name: string
  summary?: string | null
  reasons: ConceptReviewReason[]
  lastStudiedOn?: string | null
  nextReviewOn?: string | null
  reviewStage: number
  wrongCount: number
  wrongSubPoints: string[]
}

// ---- 概念讲义个人笔记（选中批注 / 整节笔记） ----

/** 只影响标签与高亮颜色，不参与 AI；同一段原文每人每个节点只留一条。 */
export type ConceptNoteType = 'SUPPLEMENT' | 'CORRECTION' | 'QUESTION'

export interface ConceptNote {
  id: number
  noteType: ConceptNoteType
  selectedText?: string | null
  contextText?: string | null
  headingId?: string | null
  headingText?: string | null
  blockIndex?: number | null
  content: string
  createdAt: string
  updatedAt: string
}

export interface ConceptNoteCreateRequest {
  noteType: ConceptNoteType
  /** 不传或为空表示整节笔记。 */
  selectedText?: string
  contextText?: string
  headingId?: string
  headingText?: string
  blockIndex?: number | null
  content: string
}

export interface ConceptNoteUpdateRequest {
  noteType: ConceptNoteType
  content: string
}

/** 概念知识 AI 习题：难度由后端枚举固定题型构成，前端只负责展示。 */
export type ConceptExerciseDifficultyCode =
  | 'BEGINNER'
  | 'INTERMEDIATE'
  | 'UPPER_INTERMEDIATE'
  | 'ADVANCED'
  | 'ULTIMATE'

export interface ConceptExerciseLevel {
  code: ConceptExerciseDifficultyCode
  label: string
  target: string
  cefrHint: string
  totalQuestions: number
  mcqCount: number
  trueFalseCount: number
  produceCount: number
  transformCount: number
  clozeCount: number
  readingCount: number
  clozeBlanks: number
  readingQuestions: number
  maxScore: number
  estimatedMinutes: number
}

export type ConceptExerciseMode = 'FULL' | 'QUICK' | 'MEMORY'

export interface ConceptMemoryMix {
  questionCount: number
  mcqCount: number
  fillBlankCount: number
  produceCount: number
}

export interface ConceptMemoryPracticeConfig {
  minQuestions: number
  maxQuestions: number
  defaultQuestions: number
  mixes: ConceptMemoryMix[]
}

export interface ConceptExerciseSetSummary {
  id: number
  mode: ConceptExerciseMode
  difficulty: ConceptExerciseDifficultyCode
  difficultyLabel: string
  totalQuestions: number
  maxScore: number
  attemptCount: number
  /** 有逐题快照的做题记录数；旧版本的交卷可能没有快照。 */
  historyCount: number
  bestScore?: number | null
  createdAt: string
  lastAttemptAt?: string | null
  /** 未交卷草稿中已作答的题数；没有草稿时为 0。 */
  draftAnsweredCount?: number
  /** 未交卷草稿最近一次保存时间；没有草稿时为空。 */
  draftUpdatedAt?: string | null
}

export interface ConceptSubPointStat {
  label: string
  attempts: number
  correct: number
  accuracy?: number | null
  weak: boolean
}

export interface ConceptExerciseSetup {
  nodeId: number
  conceptName: string
  summary?: string | null
  cefrLevel: string
  recommendedDifficulty: ConceptExerciseDifficultyCode
  aiConfigured: boolean
  levels: ConceptExerciseLevel[]
  /** 要点记忆练习的滑块范围与各题量对应的题型配比。 */
  memoryPractice?: ConceptMemoryPracticeConfig
  /** 讲义二级标题对应的细分知识点，以及当前账号的历史正确率。 */
  subPoints: ConceptSubPointStat[]
  sets: ConceptExerciseSetSummary[]
}

export interface ConceptExerciseSubQuestion {
  stem: string
  options: string[]
}

export interface ConceptExerciseQuestion {
  index: number
  type: string
  prompt: string
  options: string[]
  material?: string | null
  subQuestions: ConceptExerciseSubQuestion[]
}

export interface ConceptExerciseSetDetail {
  id: number
  mode: ConceptExerciseMode
  conceptNodeId: number
  conceptName: string
  difficulty: ConceptExerciseDifficultyCode
  difficultyLabel: string
  totalQuestions: number
  maxScore: number
  createdAt: string
  questions: ConceptExerciseQuestion[]
  /** 未交卷作答草稿；没有草稿时为空。 */
  draft?: ConceptExerciseDraftSnapshot | null
}

export interface ConceptExerciseAnswerItem {
  index: number
  answer: string
}

/** 未交卷时自动保存的作答快照，交卷后清空。 */
export interface ConceptExerciseDraftSnapshot {
  answers: ConceptExerciseAnswerItem[]
  lastQuestionIndex: number
  updatedAt: string
}

export interface ConceptExerciseSaveDraftRequest {
  answers: ConceptExerciseAnswerItem[]
  lastQuestionIndex: number
}

export interface ConceptExerciseSaveDraftResponse {
  /** 草稿被清空（所有答案为空）时为空。 */
  savedAt?: string | null
  answeredCount: number
}

export interface ConceptExerciseSubResult {
  stem: string
  options: string[]
  yourAnswer: string
  correctAnswer: string
  correct: boolean
  score: number
  maxScore: number
  explanation: string
}

export interface ConceptExerciseResultItem {
  index: number
  type: string
  prompt: string
  options: string[]
  yourAnswer: string
  correctAnswer: string
  correct: boolean
  score: number
  maxScore: number
  feedback: string
  explanation: string
  judgedBy: string
  material?: string | null
  subResults: ConceptExerciseSubResult[]
  /** 细分知识点，仅交卷后返回；练习中不展示。 */
  subPoint?: string | null
}

export interface ConceptExerciseSubmitResponse {
  score: number
  maxScore: number
  percent: number
  correctQuestions: number
  totalQuestions: number
  warning?: string | null
  submittedAt: string
  results: ConceptExerciseResultItem[]
}

export interface ConceptExerciseAttemptSummary {
  id: number
  score: number
  maxScore: number
  percent: number
  correctQuestions: number
  totalQuestions: number
  submittedAt: string
}

export interface ConceptExerciseAttemptHistory {
  setId: number
  conceptNodeId: number
  conceptName: string
  difficulty: ConceptExerciseDifficultyCode
  difficultyLabel: string
  totalQuestions: number
  maxScore: number
  attempts: ConceptExerciseAttemptSummary[]
  /** 尚未交卷的作答草稿；没有草稿时为空。 */
  draft?: ConceptExerciseDraftSnapshot | null
}

export interface ConceptExerciseAttemptDetail {
  attemptId: number
  setId: number
  conceptNodeId: number
  conceptName: string
  difficulty: ConceptExerciseDifficultyCode
  difficultyLabel: string
  totalQuestions: number
  maxScore: number
  submittedAt: string
  result: ConceptExerciseSubmitResponse
}

/** 做题记录中挂在某道题上的个人笔记，仅创建者可见。 */
export interface ConceptExerciseNote {
  id: number
  attemptId: number
  questionIndex: number
  content: string
  createdAt: string
  updatedAt: string
}

export interface ConceptExerciseNoteCreateRequest {
  questionIndex: number
  content: string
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

/** PC 复习队列：已到期（含从未复习）+ 24 小时内即将遗忘。 */
export interface VocabReviewQueueResponse {
  dueCount: number
  upcomingCount: number
  neverReviewedCount: number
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

export interface DictionarySuggestion {
  id: number
  word: string
  phoneticUk: string
  phoneticUs: string
  brief: string
}

export interface DictionarySuggestResponse {
  query: string
  provider: string
  suggestions: DictionarySuggestion[]
}

export interface DictionarySense {
  index: number
  text: string
}

export interface DictionaryWordForm {
  name: string
  value: string
}

export interface DictionaryPhrase {
  phrase: string
  translations: string[]
}

export interface DictionarySynonym {
  pos: string
  translation: string
  words: string[]
}

export interface DictionaryEntry {
  id: number
  word: string
  language: string
  direction: string
  phoneticUk: string
  phoneticUs: string
  phonetics: string[]
  senses: DictionarySense[]
  provider: string
  /** 在线词典提供的考试范围 / 词形变化 / 短语 / 同义词；离线词条为空数组。 */
  examTypes?: string[]
  wordForms?: DictionaryWordForm[]
  phrases?: DictionaryPhrase[]
  synonyms?: DictionarySynonym[]
}

/** 单词标签；详情页内 wordCount 恒为 0，仅在全局标签列表里有值。 */
export interface DictionaryTag {
  id: number
  name: string
  wordCount: number
}

/** 整组覆盖一个单词的标签；名字不存在时后端自动创建。 */
export interface DictionaryTagAssignRequest {
  tags: string[]
  /** 可选词头：在线词典独有词条没有离线 id 时用于落库。 */
  word?: string
}

export interface VocabLookup {
  /** 离线词库命中但尚未写入生词词条时为 null */
  vocabId: number | null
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
  /** 词典来源；无词典信息时为空串 */
  provider?: string
  /** 与单词详情页一致的词典完整义项；无词典信息时为空数组 */
  senses?: DictionarySense[]
  /** 在线词典的扩展字段：考试范围 / 词形变化 / 常用短语 / 同义词 */
  examTypes?: string[]
  wordForms?: DictionaryWordForm[]
  phrases?: DictionaryPhrase[]
  synonyms?: DictionarySynonym[]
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

/** 易错点：错误写法 → 正确写法 → 中文解释。 */
export interface NoteMistake {
  wrong?: string
  right: string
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
  commonMistakes?: NoteMistake[]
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

export interface DailyReview {
  date: string
  concepts: ConceptReviewItem[]
  conceptTotal: number
  conceptsReviewedToday: number
  vocab: VocabReviewQueueResponse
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
  dailyReview: DailyReview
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
  conceptNodeId: number | null
  conceptName: string | null
  durationMinutes: number
  totalScore: number
  questionCount: number
  updatedAt: string
  attemptCount: number
  bestScore: number | null
}

/** 分页试卷列表；page 从 0 开始。 */
export interface ExamPaperPage {
  items: ExamPaperSummary[]
  total: number
  page: number
  size: number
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
  wordBank?: string[] | null
}

/** Which control a composite sub-question uses. */
export type ExamAnswerMode = 'CHOICE' | 'BANK_CHOICE' | 'FILL' | 'OPEN'

/** 复合题小题的展示形态(服务端已剥离答案)。 */
export interface ExamSubQuestionView {
  stem: string
  options: string[]
  answerMode?: ExamAnswerMode | string | null
}

/** 复合题(CLOZE/READING/DIALOGUE/WORD_FORM)小题:共享材料 + 可选词框。 */
export interface ExamSubQuestionDraft {
  stem: string
  options: string[]
  answer: string
  explanation: string
  score: number
  answerMode?: ExamAnswerMode | string | null
}

export type ExamMode = 'PRACTICE' | 'EXAM'

export interface ExamAnswerItem {
  questionId: number
  answer: string
  /** 练习模式标记「不会做」：交卷时不阻塞且按错题计 */
  skipped?: boolean
}

export interface ExamAttemptSummary {
  id: number
  startedAt: string
  submittedAt: string | null
  status: string
  mode: ExamMode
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
  conceptNodeId: number | null
  conceptName: string | null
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
  conceptNodeId: number | null
}

/** 一道题的可编辑内容：导入复核、手工新增和原地编辑共用。 */
export interface ExamQuestionContent {
  type: string
  prompt: string
  options: string[]
  answer: string
  explanation: string
  score: number
  /** 复合题：共享材料原文。 */
  material?: string
  /** 复合题：小题列表(含答案与分值)，小节总分 = Σ小题分。 */
  subQuestions?: ExamSubQuestionDraft[]
  /** 复合题：补全对话的句框 / 方框选词的单词框。 */
  wordBank?: string[]
}

/** 一道 AI 解析出的草稿题（审核页可编辑，确认后入库）。 */
export interface ExamDraftItem extends ExamQuestionContent {
  tempId: number | null
  warnings: string[]
}

/** 已保存题目的完整编辑数据（仅在编辑时按需读取，做题页不下发）。 */
export interface ExamEditableQuestion extends ExamQuestionContent {
  id: number
}

export interface ExamImportDraft {
  provider: string
  model: string
  promptVersion: string
  textChars: number
  chunks: number
  questions: ExamDraftItem[]
}

/** Excel 导入校验返回的一处问题；工作表级问题可能没有 row/column。 */
export interface ExamExcelImportError {
  sheet: string
  row?: number | null
  column?: string | null
  message: string
}

export interface ExamExcelImportFailure {
  code: string
  message: string
  errors: ExamExcelImportError[]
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
  wordBank?: string[] | null
}

export interface ExamStartResponse {
  attemptId: number
  paperId: number
  paperName: string
  tagLabel: string
  mode: ExamMode
  durationMinutes: number
  totalScore: number
  startedAt: string
  /** 练习模式无截止时间 */
  deadline?: string | null
  resumed: boolean
  savedAnswers: ExamAnswerItem[]
  lastQuestionIndex: number
  questions: ExamStartQuestion[]
}

export interface ExamProgressRequest {
  answers: ExamAnswerItem[]
  lastQuestionIndex: number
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
  wordBank?: string[] | null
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
  answerMode?: ExamAnswerMode | string | null
  judgedBy?: string | null
  feedback?: string | null
}

export interface ExamSubmitResponse {
  attemptId: number
  paperId: number
  paperName: string
  tagLabel: string
  status: string
  mode: ExamMode
  score: number
  totalScore: number
  overtime: boolean
  elapsedSeconds: number | null
  submittedAt: string | null
  results: ExamResultItem[]
}

// ---- 词形变化训练 ---------------------------------------------------------

export type WordFormCategoryCode =
  | 'NOUN_PLURAL'
  | 'NOUN_COUNTABILITY'
  | 'ADJ_ADVERB'
  | 'VERB_PAST'
  | 'VERB_PAST_PARTICIPLE'
  | 'VERB_THIRD_PERSON'
  | 'VERB_PRESENT_PARTICIPLE'
  | 'ADJ_COMPARATIVE'
  | 'ADJ_SUPERLATIVE'

export type WordFormMode = 'CATEGORY' | 'MIXED' | 'MISTAKE'

export interface WordFormLevelStat {
  value: number
  label: string
  itemCount: number
}

export interface WordFormCategoryStat {
  code: WordFormCategoryCode
  label: string
  group: string
  description: string
  itemCount: number
  answeredCount: number
  correctCount: number
  accuracy: number
  mistakeCount: number
}

export interface WordFormUnfinishedSession {
  id: number
  mode: WordFormMode
  modeLabel: string
  category?: WordFormCategoryCode | null
  categoryLabel?: string | null
  answeredCount: number
  totalQuestions: number
}

export interface WordFormSessionSummary {
  id: number
  mode: WordFormMode
  modeLabel: string
  category?: WordFormCategoryCode | null
  categoryLabel?: string | null
  totalQuestions: number
  correctCount: number
  percent: number
  createdAt: string
}

export interface WordFormOverview {
  totalItems: number
  answeredCount: number
  correctCount: number
  accuracy: number
  mistakeCount: number
  todayAnswered: number
  level?: number | null
  levels: WordFormLevelStat[]
  categories: WordFormCategoryStat[]
  unfinished?: WordFormUnfinishedSession | null
  recentSessions: WordFormSessionSummary[]
}

export interface WordFormQuestion {
  itemId: number
  category: WordFormCategoryCode
  categoryLabel: string
  level: number
  levelLabel: string
  prompt: string
  hint?: string | null
  options: string[]
  answered: boolean
  yourAnswer?: string | null
  correct?: boolean | null
  correctAnswer?: string | null
  explanation?: string | null
  example?: string | null
}

export interface WordFormSessionDetail {
  id: number
  mode: WordFormMode
  modeLabel: string
  category?: WordFormCategoryCode | null
  categoryLabel?: string | null
  level?: number | null
  levelLabel: string
  totalQuestions: number
  answeredCount: number
  correctCount: number
  finished: boolean
  createdAt: string
  questions: WordFormQuestion[]
}

export interface WordFormStartRequest {
  mode: WordFormMode
  category?: WordFormCategoryCode | null
  level?: number | null
  count?: number
}

export interface WordFormStartResponse {
  sessionId: number
  totalQuestions: number
}

export interface WordFormAnswerResponse {
  itemId: number
  correct: boolean
  correctAnswer: string
  explanation: string
  example?: string | null
  answeredCount: number
  correctCount: number
}

export interface WordFormCategoryResult {
  category: WordFormCategoryCode
  label: string
  total: number
  correct: number
}

export interface WordFormResultItem {
  itemId: number
  category: WordFormCategoryCode
  categoryLabel: string
  prompt: string
  hint?: string | null
  options: string[]
  yourAnswer?: string | null
  correctAnswer: string
  correct: boolean
  explanation: string
  example?: string | null
}

export interface WordFormSessionResult {
  sessionId: number
  mode: WordFormMode
  modeLabel: string
  category?: WordFormCategoryCode | null
  categoryLabel?: string | null
  level?: number | null
  levelLabel: string
  totalQuestions: number
  answeredCount: number
  correctCount: number
  percent: number
  durationSeconds: number
  byCategory: WordFormCategoryResult[]
  results: WordFormResultItem[]
}
