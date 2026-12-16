<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Plus } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { dictionaryApi } from '@/api'
import { errorMessage } from '@/utils/error'
import type { DictionaryEntry, DictionaryTag } from '@/types/api'

const route = useRoute()
const router = useRouter()

const entry = ref<DictionaryEntry | null>(null)
const loading = ref(true)
const error = ref('')

/* ---------- 单词标签：右下角标签卡，点击进入原地多选下拉 ---------- */
const tags = ref<string[]>([])
const allTags = ref<string[]>([])
const tagsLoading = ref(false)
const tagEditing = ref(false)
const tagDraft = ref<string[]>([])
const tagSaving = ref(false)

const tagOptions = computed(() => {
  // 当前已选但全局列表里没有的名字（新创建的）也要出现在选项里。
  const extra = tagDraft.value.filter((name) => !allTags.value.includes(name))
  return [...allTags.value, ...extra]
})

const POS_PATTERN = /^([a-zA-Z]+\.(?:\s*[&/,]\s*[a-zA-Z]+\.)*)\s+(.+)$/

const directionLabel = computed(() => {
  const direction = entry.value?.direction
  if (direction === 'en2ch') return '英汉 · EN → ZH'
  if (direction === 'ch2en') return '汉英 · ZH → EN'
  return direction || '未知方向'
})

const languageLabel = computed(() => {
  const language = entry.value?.language
  if (language === 'en') return '英语'
  if (language === 'zh') return '中文'
  return language || '未知'
})

const isChineseHeadword = computed(() => entry.value?.direction === 'ch2en')

const providerLabel = computed(() => {
  const provider = entry.value?.provider
  if (provider === 'youdao-online') return '有道在线词典'
  if (provider === 'youdao-offline') return '有道离线词库'
  return provider || '未知来源'
})

const examTypes = computed(() => entry.value?.examTypes ?? [])
const wordForms = computed(() => entry.value?.wordForms ?? [])
const phrases = computed(() => entry.value?.phrases ?? [])
const synonyms = computed(() => entry.value?.synonyms ?? [])

const phoneticCards = computed(() => {
  const value = entry.value
  if (!value) return []
  const uk = value.phoneticUk?.trim()
  const us = value.phoneticUs?.trim()
  // 汉英词条的“音标”实际是拼音，不能标成英音/美音。
  if (value.direction === 'ch2en') {
    const values = (value.phonetics ?? []).filter(Boolean)
    const list = values.length > 0 ? values : [uk, us].filter((item): item is string => Boolean(item))
    return list.map((item, index) => ({
      label: list.length > 1 ? `读音 ${index + 1}` : '拼音',
      value: item,
    }))
  }
  if (uk && us && uk !== us) {
    return [
      { label: '英音', value: uk },
      { label: '美音', value: us },
    ]
  }
  if (uk && us) return [{ label: '英音 / 美音', value: uk }]
  const single = uk || us
  if (single) return [{ label: '音标', value: single }]
  return []
})

const senseRows = computed(() =>
  (entry.value?.senses ?? []).map((sense) => {
    const match = POS_PATTERN.exec(sense.text.trim())
    return {
      index: sense.index,
      pos: match ? match[1] : '',
      body: match ? match[2] : sense.text,
    }
  }),
)

const metaRows = computed(() => {
  const value = entry.value
  if (!value) return []
  return [
    { label: '词库方向', value: directionLabel.value },
    { label: '语言', value: languageLabel.value },
    { label: '释义条数', value: `${value.senses.length} 条` },
    {
      label: isChineseHeadword.value ? '读音数量' : '音标数量',
      value: `${value.phonetics.length} 个`,
    },
    { label: '数据来源', value: providerLabel.value },
  ]
})

async function load() {
  const raw = String(route.params.word ?? '').trim()
  if (!raw) {
    entry.value = null
    loading.value = false
    error.value = '链接无效，请回到查词页重新选择单词'
    return
  }

  loading.value = true
  error.value = ''
  try {
    // 纯数字仍按旧的离线 id 读取；普通词头走在线优先的精确查询。
    const legacyId = /^\d+$/.test(raw) ? Number(raw) : null
    entry.value =
      legacyId !== null && Number.isSafeInteger(legacyId) && legacyId > 0
        ? await dictionaryApi.word(legacyId)
        : await dictionaryApi.lookup(raw)
    document.title = `${entry.value.word} · 单词详情 · Tech English`
  } catch (err) {
    entry.value = null
    error.value = errorMessage(err, '没有找到这个单词')
  } finally {
    loading.value = false
  }
  // 标签加载失败不阻塞词条展示；下拉打开时会再拉一次全局标签。
  if (entry.value) {
    loadTags(entry.value.id)
  }
}

async function loadTags(id: number) {
  tagsLoading.value = true
  try {
    const [current, all] = await Promise.all([
      dictionaryApi.wordTags(id),
      dictionaryApi.tags().catch(() => [] as DictionaryTag[]),
    ])
    tags.value = current.map((tag) => tag.name)
    allTags.value = all.map((tag) => tag.name)
    tagEditing.value = false
  } catch {
    tags.value = []
  } finally {
    tagsLoading.value = false
  }
}

function startTagEdit() {
  if (tagsLoading.value || tagSaving.value) return
  tagDraft.value = [...tags.value]
  tagEditing.value = true
}

/** 下拉收起/失焦时整组提交，回到展示态。 */
async function commitTagEdit() {
  if (!tagEditing.value || tagSaving.value) return
  const current = entry.value
  if (!current) {
    tagEditing.value = false
    return
  }
  const id = current.id
  tagSaving.value = true
  try {
    const saved = await dictionaryApi.assignWordTags(id, tagDraft.value, current.word)
    tags.value = saved.map((tag) => tag.name)
    saved.forEach((tag) => {
      if (!allTags.value.includes(tag.name)) allTags.value.push(tag.name)
    })
    tagEditing.value = false
  } catch (err) {
    ElMessage.error(errorMessage(err, '保存标签失败'))
    // 保留编辑态和草稿，用户可以重试或手动收起。
  } finally {
    tagSaving.value = false
  }
}

/** 保存失败后收起时不再提交，直接回到上次成功的展示值。 */
function cancelTagEdit() {
  tagDraft.value = [...tags.value]
  tagEditing.value = false
}

watch(() => route.params.word, load, { immediate: true })
</script>

<template>
  <div class="page word-page">
    <button type="button" class="back" @click="router.push('/dictionary')">
      <el-icon><ArrowLeft /></el-icon>
      返回查词
    </button>

    <section v-if="loading" class="card card-pad loading-card">
      <el-skeleton :rows="4" animated />
    </section>

    <div v-else-if="error" class="empty">
      <span class="empty-icon">?</span>
      <strong>{{ error }}</strong>
      <p>换一个单词，或回到查词页重新输入。</p>
      <el-button type="primary" @click="router.push('/dictionary')">去查词</el-button>
    </div>

    <template v-else-if="entry">
      <header class="word-hero card">
        <div class="hero-top">
          <div>
            <p class="eyebrow">{{ directionLabel }} · {{ languageLabel }}</p>
            <h1 class="word-title">{{ entry.word }}</h1>
          </div>
          <span class="pill green">{{ entry.senses.length }} 条释义</span>
        </div>

        <div v-if="phoneticCards.length" class="phonetic-row">
          <div
            v-for="card in phoneticCards"
            :key="card.label"
            class="phonetic-card"
          >
            <span>{{ card.label }}</span>
            <strong>/{{ card.value }}/</strong>
          </div>
        </div>
        <p v-else class="no-phonetic">
          {{ isChineseHeadword ? '该词条没有收录拼音' : '该词条没有收录音标' }}
        </p>

        <div v-if="examTypes.length" class="exam-row">
          <span class="exam-label">考试范围</span>
          <span v-for="exam in examTypes" :key="exam" class="pill">
            {{ exam }}
          </span>
        </div>
      </header>

      <div class="detail-grid">
        <div class="detail-main">
          <section class="card card-pad definitions">
            <div class="section-head">
              <h2 class="section-title">释义</h2>
              <span class="faint small">{{ entry.senses.length }} 个义项</span>
            </div>

            <ol v-if="senseRows.length" class="sense-list">
              <li
                v-for="sense in senseRows"
                :key="sense.index"
                class="sense-item"
              >
                <span class="sense-index">{{ sense.index + 1 }}</span>
                <div class="sense-body">
                  <span v-if="sense.pos" class="sense-pos">{{ sense.pos }}</span>
                  <p>{{ sense.body }}</p>
                </div>
              </li>
            </ol>

            <div v-else class="empty inner-empty">
              <span class="empty-icon">Aa</span>
              <strong>该词条没有可展示的释义</strong>
            </div>
          </section>

          <section v-if="wordForms.length" class="card card-pad extra-card">
            <div class="section-head">
              <h2 class="section-title">词形变化</h2>
              <span class="faint small">{{ wordForms.length }} 项</span>
            </div>
            <dl class="form-grid">
              <div
                v-for="(form, index) in wordForms"
                :key="`${form.name}-${index}`"
              >
                <dt>{{ form.name }}</dt>
                <dd>{{ form.value }}</dd>
              </div>
            </dl>
          </section>

          <section v-if="phrases.length" class="card card-pad extra-card">
            <div class="section-head">
              <h2 class="section-title">常用短语</h2>
              <span class="faint small">{{ phrases.length }} 条</span>
            </div>
            <ul class="phrase-list">
              <li
                v-for="(item, index) in phrases"
                :key="`${item.phrase}-${index}`"
              >
                <strong>{{ item.phrase }}</strong>
                <p>{{ item.translations.join('；') }}</p>
              </li>
            </ul>
          </section>

          <section v-if="synonyms.length" class="card card-pad extra-card">
            <div class="section-head">
              <h2 class="section-title">同义词</h2>
              <span class="faint small">{{ synonyms.length }} 组</span>
            </div>
            <div class="synonym-list">
              <div
                v-for="(group, index) in synonyms"
                :key="`${group.pos}-${index}`"
                class="synonym-item"
              >
                <div class="synonym-words">
                  <span v-if="group.pos" class="sense-pos">{{ group.pos }}</span>
                  <span
                    v-for="item in group.words"
                    :key="item"
                    class="synonym-chip"
                  >
                    {{ item }}
                  </span>
                </div>
                <p v-if="group.translation">{{ group.translation }}</p>
              </div>
            </div>
          </section>

          <section class="card card-pad tag-card">
            <div class="section-head">
              <h2 class="section-title">标签</h2>
              <span class="faint small">{{ tags.length ? `${tags.length} 个` : '未设置' }}</span>
            </div>

            <!-- 编辑态：原地多选下拉，选项 = 全局标签，输入新名回车即创建。 -->
            <el-select
              v-if="tagEditing"
              v-model="tagDraft"
              class="tag-select"
              multiple
              filterable
              allow-create
              default-first-option
              :loading="tagSaving"
              placeholder="选择或输入新标签…"
              @visible-change="(open: boolean) => (open ? undefined : commitTagEdit())"
            >
              <el-option v-for="name in tagOptions" :key="name" :label="name" :value="name" />
            </el-select>
            <p v-if="tagEditing" class="tag-hint">
              输入新标签名回车即可创建；点空白处收起并保存。
            </p>

            <!-- 展示态：有标签点标签编辑，无标签只有一个加号图标。 -->
            <template v-else>
              <div v-if="tags.length" class="tag-row">
                <button
                  v-for="name in tags"
                  :key="name"
                  type="button"
                  class="pill green tag-chip"
                  title="点击编辑标签"
                  @click="startTagEdit()"
                >
                  {{ name }}
                </button>
                <button
                  type="button"
                  class="tag-add"
                  title="添加标签"
                  @click="startTagEdit()"
                >
                  <el-icon><Plus /></el-icon>
                </button>
              </div>
              <div v-else class="tag-empty" @click="startTagEdit()">
                <button type="button" class="tag-add" title="添加标签" @click="startTagEdit()">
                  <el-icon><Plus /></el-icon>
                </button>
                <span class="faint small">还没有标签，点加号添加</span>
              </div>
            </template>
          </section>
        </div>

        <aside class="side">
          <section class="card card-pad info-card">
            <h2 class="section-title">词条信息</h2>
            <dl class="meta-list">
              <div v-for="row in metaRows" :key="row.label">
                <dt>{{ row.label }}</dt>
                <dd>{{ row.value }}</dd>
              </div>
            </dl>
          </section>

          <section class="card card-pad tip-card">
            <p class="tip-title">关于发音</p>
            <p class="tip-body">
              {{
                isChineseHeadword
                  ? `拼音来自${providerLabel}，不含真人发音音频。`
                  : `音标来自${providerLabel}，不含真人发音音频。英音 / 美音按词条原始顺序展示。`
              }}
            </p>
          </section>
        </aside>
      </div>
    </template>
  </div>
</template>

<style scoped>
.word-page {
  width: min(1000px, 100%);
  margin: 0 auto;
}

.back {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 16px;
  padding: 6px 0;
  border: 0;
  background: transparent;
  color: var(--muted);
  font-size: 13px;
  cursor: pointer;
  transition: color 140ms ease;
}

.back:hover {
  color: var(--green);
}

.loading-card {
  min-height: 300px;
}

.word-hero {
  position: relative;
  overflow: hidden;
  padding: 30px 32px;
  background: linear-gradient(135deg, var(--wash-a), var(--wash-b));
}

.word-hero::after {
  position: absolute;
  right: -40px;
  bottom: -90px;
  width: 260px;
  height: 260px;
  border-radius: 50%;
  background: radial-gradient(circle, var(--green-3), transparent 66%);
  content: '';
  opacity: 0.8;
  pointer-events: none;
}

.hero-top {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
}

.word-title {
  max-width: 100%;
  overflow-wrap: anywhere;
  font-family: var(--font-reading);
  font-size: clamp(42px, 6vw, 66px);
  font-weight: 600;
  letter-spacing: -0.045em;
  line-height: 1.02;
}

.phonetic-row {
  position: relative;
  z-index: 1;
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 24px;
}

.phonetic-card {
  display: flex;
  align-items: baseline;
  gap: 10px;
  padding: 10px 14px;
  border: 1px solid var(--green-line);
  border-radius: 12px;
  background: var(--surface);
}

.phonetic-card span {
  color: var(--muted);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.08em;
  white-space: nowrap;
}

.phonetic-card strong {
  color: var(--green);
  font-family: var(--font-mono);
  font-size: 15px;
  font-weight: 500;
  overflow-wrap: anywhere;
}

.no-phonetic {
  position: relative;
  z-index: 1;
  margin-top: 22px;
  color: var(--faint);
  font-size: 12px;
}

.exam-row {
  position: relative;
  z-index: 1;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 16px;
}

.exam-label {
  color: var(--muted);
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.06em;
}

.detail-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.6fr) minmax(250px, 0.9fr);
  align-items: start;
  gap: 18px;
  margin-top: 18px;
}

.detail-main {
  display: grid;
  min-width: 0;
  gap: 18px;
}

/* 右下角的标签卡：默认只占一小条，视觉上贴在释义卡下方。 */
.tag-card {
  display: grid;
  gap: 14px;
  justify-items: start;
}

.tag-row,
.tag-empty {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.tag-chip {
  cursor: pointer;
  transition: 140ms ease;
}

.tag-chip:hover {
  border-color: var(--green);
  box-shadow: 0 0 0 3px var(--green-soft);
}

/* 无标签时的加号小图标：点击原地变成多选下拉。 */
.tag-add {
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  padding: 0;
  border: 1px dashed var(--green-line);
  border-radius: 999px;
  background: var(--green-soft);
  color: var(--green);
  font-size: 13px;
  cursor: pointer;
  transition: 140ms ease;
}

.tag-add:hover {
  border-style: solid;
  border-color: var(--green);
  background: var(--green-3);
}

.tag-empty {
  cursor: pointer;
}

.tag-select {
  width: 100%;
}

.tag-hint {
  margin: 0;
  color: var(--faint);
  font-size: 11px;
}

.definitions {
  min-width: 0;
}

.extra-card {
  min-width: 0;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(170px, 1fr));
  gap: 10px;
  margin: 14px 0 0;
}

.form-grid div {
  display: grid;
  gap: 4px;
  padding: 10px 12px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: var(--surface-3);
}

.form-grid dt {
  color: var(--muted);
  font-size: 11px;
}

.form-grid dd {
  margin: 0;
  color: var(--ink-soft);
  font-family: var(--font-reading);
  font-size: 16px;
  font-weight: 600;
  overflow-wrap: anywhere;
}

.phrase-list {
  display: grid;
  gap: 0;
  margin: 12px 0 0;
  padding: 0;
  list-style: none;
}

.phrase-list li {
  padding: 12px 2px;
  border-bottom: 1px solid var(--line);
}

.phrase-list li:last-child {
  border-bottom: 0;
  padding-bottom: 2px;
}

.phrase-list strong {
  color: var(--ink);
  font-family: var(--font-reading);
  font-size: 15px;
  font-weight: 600;
}

.phrase-list p {
  margin-top: 4px;
  color: var(--muted);
  font-size: 13px;
  line-height: 1.65;
  overflow-wrap: anywhere;
}

.synonym-list {
  display: grid;
  gap: 12px;
  margin-top: 14px;
}

.synonym-item {
  display: grid;
  gap: 6px;
}

.synonym-words {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.synonym-chip {
  padding: 3px 9px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--surface-3);
  color: var(--ink-soft);
  font-family: var(--font-mono);
  font-size: 12px;
}

.synonym-item p {
  color: var(--muted);
  font-size: 13px;
  line-height: 1.65;
  overflow-wrap: anywhere;
}

.sense-list {
  display: grid;
  gap: 0;
  margin: 0;
  padding: 0;
  list-style: none;
}

.sense-item {
  display: flex;
  gap: 14px;
  padding: 14px 2px;
  border-bottom: 1px solid var(--line);
}

.sense-item:last-child {
  border-bottom: 0;
  padding-bottom: 4px;
}

.sense-index {
  display: grid;
  place-items: center;
  flex: 0 0 auto;
  width: 24px;
  height: 24px;
  margin-top: 2px;
  border-radius: 8px;
  background: var(--surface-3);
  color: var(--faint);
  font-family: var(--font-mono);
  font-size: 10px;
}

.sense-body {
  min-width: 0;
}

.sense-pos {
  display: inline-block;
  margin-bottom: 5px;
  padding: 2px 7px;
  border-radius: 5px;
  background: var(--green-soft);
  color: var(--green);
  font-family: var(--font-mono);
  font-size: 10px;
  font-weight: 700;
}

.sense-body p {
  color: var(--ink-soft);
  font-size: 15px;
  line-height: 1.75;
  overflow-wrap: anywhere;
}

.inner-empty {
  padding: 36px 16px;
}

.side {
  min-width: 0;
}

.meta-list {
  display: grid;
  margin: 14px 0 0;
}

.meta-list div {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 16px;
  padding: 10px 0;
  border-bottom: 1px solid var(--line);
}

.meta-list div:last-child {
  border-bottom: 0;
  padding-bottom: 0;
}

.meta-list dt {
  color: var(--muted);
  font-size: 12px;
  white-space: nowrap;
}

.meta-list dd {
  margin: 0;
  color: var(--ink-soft);
  font-size: 12px;
  font-weight: 600;
  text-align: right;
  overflow-wrap: anywhere;
}

.tip-card {
  margin-top: 14px;
  border-style: dashed;
  background: transparent;
  box-shadow: none;
}

.tip-title {
  color: var(--ink-soft);
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.04em;
}

.tip-body {
  margin-top: 7px;
  color: var(--faint);
  font-size: 12px;
  line-height: 1.7;
}

@media (max-width: 820px) {
  .word-hero {
    padding: 24px;
  }

  .hero-top {
    flex-direction: column;
    gap: 12px;
  }

  .detail-grid {
    grid-template-columns: 1fr;
  }
}
</style>
