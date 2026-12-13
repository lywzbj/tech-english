<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft } from '@element-plus/icons-vue'
import { dictionaryApi } from '@/api'
import { errorMessage } from '@/utils/error'
import type { DictionaryEntry } from '@/types/api'

const route = useRoute()
const router = useRouter()

const entry = ref<DictionaryEntry | null>(null)
const loading = ref(true)
const error = ref('')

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
    { label: '数据来源', value: '有道离线词库' },
  ]
})

async function load() {
  const id = Number(route.params.id)
  if (!Number.isInteger(id) || id <= 0) {
    entry.value = null
    loading.value = false
    error.value = '链接无效，请回到查词页重新选择单词'
    return
  }

  loading.value = true
  error.value = ''
  try {
    entry.value = await dictionaryApi.word(id)
    document.title = `${entry.value.word} · 单词详情 · Tech English`
  } catch (err) {
    entry.value = null
    error.value = errorMessage(err, '没有找到这个单词')
  } finally {
    loading.value = false
  }
}

watch(() => route.params.id, load, { immediate: true })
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
      </header>

      <div class="detail-grid">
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
                  ? '拼音来自离线词库，不含真人发音音频。'
                  : '音标来自离线词库，不含真人发音音频。英音 / 美音按词库原始顺序展示。'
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

.detail-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.6fr) minmax(250px, 0.9fr);
  align-items: start;
  gap: 18px;
  margin-top: 18px;
}

.definitions {
  min-width: 0;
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
