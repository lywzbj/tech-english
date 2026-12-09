# Architecture

Tech English is a modular monolith built for one learner first, with multi-user-ready data boundaries.

## Runtime

```text
Vue 3 SPA (Vite)
  └─ /api proxy → Spring Boot :8080
Spring Boot 3.5 / Java 17
  ├─ identity        setup, login, JWT, refresh cookie, profile
  ├─ grammar         topic tree, lessons, exercises, mastery
  ├─ concept         global concept tree, Markdown lectures
  ├─ wordform        built-in word-form bank, deterministic drills, progress
  ├─ vocabulary      word bank, SM-2 scheduling
  ├─ reading         articles, questions, import, reading sessions
  ├─ plan            daily tasks, completion
  ├─ dashboard       aggregate learning state
  ├─ vector          embeddings, sqlite-vec KNN, keyword fallback
  ├─ ai              Spring AI ChatClient gateway, prompt + validation + logs
  └─ seed            first-run content importer
SQLite (default) / MySQL 8 (mysql profile)
```

## Backend rules

- Package by feature, not by layer. Each module owns its controller, service, repository, entities and DTOs.
- SQLite is the default runtime. Flyway Community has no SQLite dialect, so `SqliteSchemaMigrator` applies `db/migration/sqlite` and records versions in `schema_version`. JPA runs with `ddl-auto=none` there.
- MySQL is opt-in through the `mysql` profile: Flyway applies `db/migration/mysql` and JPA runs with `ddl-auto=validate`.
- AI calls do not run inside long database transactions. The server reads context, calls AI, validates output, then persists in a transaction.
- Learning state is deterministic: answer grading, SM-2 intervals, unlock conditions and plan minutes are computed by services, not by the model.
- Word-form drills are fully deterministic: the bank lives in `seed/word-forms/*.json`, grading normalises case/whitespace/apostrophes and matches accepted variants, and the mistake book is derived from `ever_wrong && consecutive_correct < 2`. No AI call is involved.
- All learner data is scoped by `user_id`. Do not trust a userId supplied by the client.
- Global reference/content tables (grammar topics/lessons, reading tags/articles, concept nodes) have no `user_id`; per-user state stays in the learning tables.
- The app remains usable when AI is unavailable: vocabulary, grammar, reading questions and plans work without it.

## AI gateway

- `AiGateway` is the only place that calls a model. It uses Spring AI's `ChatClient`; `AiClientConfiguration` builds an `OpenAiChatModel` from `app.ai.*` for `AI_PROVIDER=deepseek|openai`.
- The OpenAI starter auto-configuration is intentionally not used: it requires an API key at startup, while this app must run in mock mode with no key.
- `AI_PROVIDER=mock` wires a `MockChatModel` (a Spring AI `ChatModel`) instead, so mock and remote share one code path.
- Chat options request JSON mode (`response_format: json_object`). The gateway calls `responseEntity(converter)`, so Spring AI injects the `BeanOutputConverter` format instructions into the prompt and returns the parsed entity together with the `ChatResponse`. A tolerant converter wrapper returns a null entity instead of throwing on malformed JSON, which keeps the raw text and finish reason available: plain-text replies still pass through, while broken JSON (usually output cut off by the token limit) is replaced with a readable retry hint and logged as `DEGRADED`, so the learner never sees half-finished JSON.
- `prompts/explain/v2.md` is versioned and caps the answer length (250 Chinese characters, 3 grammar points, 4 vocabulary items). `AI_MAX_OUTPUT_TOKENS` defaults to 3000 so a full structured answer fits. `AiCallLog` records provider, model, prompt version, latency, status and input/output token usage from Spring AI metadata.
- Requests use the configured `AI_TIMEOUT_SECONDS` read timeout and one Spring AI retry for transient failures. Concept-practice generation runs three larger calls (objective, cloze, reading); it uses a second `ChatClient` built with `AI_HEAVY_TIMEOUT_SECONDS` (default 180) and a 12k output budget so a 25-item paper does not hit the interactive 45s timeout.
- Imported text is treated as untrusted data; it is never merged into the system prompt as instructions.
- Imported markdown is normalized at write time (`MarkdownNormalizer`): empty HTML anchors (`<a id="s2-foo"></a>`) and comments are stripped, and in-document `#anchor` links are retargeted to the heading ids markdown-it-anchor generates (levels 2-5, slug contract in frontend `utils/markdown.ts`). Clean markdown is the single stored source; the renderer keeps `html:false`.
- Markdown is sanitized in the browser with DOMPurify. URL import blocks loopback, private and link-local addresses.

## Vector index

- `EmbeddingService` uses the local hashing embedder by default (384 dimensions, no API key) and can call an OpenAI-compatible `/embeddings` endpoint when `EMBEDDING_PROVIDER=openai`.
- `VectorSearchService` indexes article chunks and vocabulary entries at startup and after article import (`ArticleImportedEvent`, after commit). Each chunk stores a SHA-256 hash so unchanged text is not re-embedded.
- On SQLite, `SqliteVecIndex` loads the optional `vec0` extension and keeps a `vec0` virtual table aligned with `embedding_document` row ids. KNN results are converted from L2 distance to cosine score.
- If the extension is missing or fails, search falls back to Java cosine over stored JSON vectors, then to token-overlap keyword search if the embedding provider is unavailable.
- MySQL stores vectors as JSON and uses the Java path; no vector-specific MySQL type is required.

## Data groups

```text
identity:  app_user, learner_profile, refresh_token
content:   grammar_topic, grammar_lesson, concept_node, concept_exercise_set,
           question, vocab_entry, reading_article, reading_question,
           word_form_item
learning:  grammar_progress, exercise_attempt, question_attempt, concept_exercise_attempt,
           concept_note, user_vocab, vocab_review, reading_session, learning_event,
           word_form_session, word_form_session_item, word_form_progress
planning:  study_task
AI:        ai_call_log
vector:    embedding_document (+ optional SQLite vec0 table embedding_vec)
```

Flexible content such as exercises, options and examples is stored as JSON strings in `TEXT` columns. Fields used for filtering, sorting or scheduling are explicit indexed columns.

Concept-practice papers are per-learner: `concept_exercise_set` owns the difficulty, question count, max score and best-score summary; each top-level question is a `question` row with `domain=CONCEPT` and `concept_set_id` (composite cloze/reading items use `material` + `sub_questions_json`). Deleting a concept node or set cascades to its questions; `question_attempt` rows remain as the append-only ledger.

Every graded submission also writes one `concept_exercise_attempt` row with the score summary and a JSON snapshot of the result items, `warning` included. That snapshot is the review source: reopening a sitting shows exactly the prompt, the learner's answer, the correct answer and the explanation from that moment, without re-grading. `question_attempt` stays the per-question ledger used for statistics.

`question.sub_point` carries the lecture section an AI-generated item tests. The service derives the allowed labels from level-2 lecture headings (`ConceptSubPointExtractor`), skipping boilerplate sections such as 学习目标 / 常见错误 / 一页速查 / 自测, and requires the model to copy one label into every generated item (prompt v3). The label is not sent to the practice page; it appears only in the post-submit review. `ConceptSubPointPlanner` joins the labels with the learner's all-time wrong-answer counts and produces a deterministic allocation for the next section: a weak point gets more target items, while a point with no history still gets coverage. Allocation is advisory to the model because the paper's type mix is fixed, but the tags and the weighting inputs are computed server-side.

Grading is rule-based for choice/composite items (partial credit per sub-question) and uses the `exercise-judge` prompt for sentence-making/rewriting; a judge failure degrades those items to zero with a retry hint instead of losing the attempt.

`ConceptTreeSeeder` writes the built-in grammar skeleton (`seed/concept-tree.json`) only while the root still has no children: 初中 / 高中 / 英语四级 / 英语六级 / 雅思 7 分, 5 stages, 17 categories and 104 knowledge points. A leaf may reference a Markdown file under `seed/concepts/` plus a summary; the 12 初中「词法基础」nodes ship with lectures, and leaves without a lecture stay empty so lectures are authored per node later. Once the tree is populated the seeder never adds or resurrects nodes.

`concept_note` stores a learner's private notes on a lecture: an anchored passage (`selected_text` + `text_hash` + `block_index` + nearest heading) or a whole-node note (anchor columns null). Both are scoped by `user_id`; the global lecture is never mutated. Deleting a concept node cascades to its notes and concept exercise sets.

`WordFormSeeder` syncs the word-form bank from `seed/word-forms/*.json` by `item_key` on every boot: missing items are inserted, existing text is updated, and rows removed from the JSON are left alone so learner progress survives. The bank has 9 categories and 410 items; prompts are generated from the category, and countability items carry their choice list.

## Frontend

- Vue 3 + TypeScript strict mode + Vite.
- Element Plus provides form and dialog primitives; the reading and path views are custom.
- Pinia owns auth/profile state. Access JWTs live in memory; refresh tokens are HttpOnly cookies.
- `http.ts` performs single-flight refresh-token rotation on 401 and dispatches `auth:expired` if refresh fails.
- Article markdown is rendered with `markdown-it` + `markdown-it-anchor`, highlighted with a small set of highlight.js languages, and sanitized with DOMPurify.
- `useTaskCompletion` marks the matching daily task complete after grammar, vocabulary or reading work.
- `SearchView` queries `/api/v1/search`, links article hits to the reader and vocabulary hits to the filtered word bank.
- `ConceptKnowledgeView` renders the global concept tree with `el-tree`; hovering a tree node reveals add-subdirectory/add-node/edit/delete actions, while the right panel shows only the selected node's name and summary plus a study button. `ConceptNodeFormView` is a dedicated full-height add/edit page with a two-pane `MarkdownEditor` and a summary textarea; `ConceptStudyView` renders the lecture Markdown in a wide reading layout and links to practice. Parent selection uses `el-tree-select` and excludes the node's own subtree.
- `ConceptExerciseSetupView` shows five difficulty cards (counts come from the backend), the learner's CEFR recommendation, sub-point accuracy chips (weak points are highlighted) and previously generated sets; `ConceptExercisePracticeView` follows the exam sitting layout (one focused question, question map in a right-side `ContentDrawer`, submit confirmation) and reuses `QuestionChoice` / `QuestionComposite` / `QuestionOpen`; `ConceptExerciseResult` renders the score card and per-question review, including the sub-point tag. `ConceptExerciseHistoryView` lists every sitting of one set and `ConceptExerciseAttemptView` reopens a stored snapshot with the same result component.
- `WordFormHomeView` shows the 9 category cards grouped by noun/verb/adjective-adverb, difficulty and question-count filters, mixed/mistake entry points and recent sessions. `WordFormPracticeView` asks one item at a time, grades immediately per item (single-line input or countability radios), focuses the next button for Enter-to-continue, and resumes at the first unanswered item after a refresh. `WordFormResult` renders the score card, category breakdown and per-item review.
- Skins: three themes (white day / pale-yellow eye-comfort / black night) selected via `ThemeSwitcher` in the topbar. All colors live in `styles/main.css` as CSS custom properties switched by `html[data-theme]`; `composables/useTheme.ts` persists the choice and toggles Element Plus's `dark` class (plus its own dark css-vars import) at night. Colors must be added as tokens here — components must not hardcode hex.

## Deliberate omissions

No Redis, message queue, external vector service or microservices in this version. The vector index is local SQLite and the embedding model is swappable; add a dedicated vector database only after real usage shows the need.
