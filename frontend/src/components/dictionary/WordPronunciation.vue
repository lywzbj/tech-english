<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Headset } from '@element-plus/icons-vue'

/**
 * 有道词典在线发音：type=1 英音，type=2 美音。
 * 由浏览器直接请求音频并播放，不经过后端，也不需要在服务端保存密钥。
 */
type AccentKey = 'uk' | 'us'

const props = withDefaults(
  defineProps<{
    word: string
    size?: 'small' | 'default'
  }>(),
  { size: 'default' },
)

const ACCENTS: ReadonlyArray<{
  key: AccentKey
  label: string
  type: 1 | 2
  title: string
}> = [
  { key: 'uk', label: '英音', type: 1, title: '播放英式发音' },
  { key: 'us', label: '美音', type: 2, title: '播放美式发音' },
]

const active = ref<{ accent: AccentKey; phase: 'loading' | 'playing' } | null>(null)
let audio: HTMLAudioElement | null = null
let playToken = 0

function voiceUrl(word: string, type: 1 | 2) {
  return `https://dict.youdao.com/dictvoice?audio=${encodeURIComponent(word)}&type=${type}`
}

function teardown() {
  if (audio) {
    audio.onended = null
    audio.onerror = null
    audio.pause()
    audio = null
  }
  active.value = null
}

function stop() {
  playToken += 1
  teardown()
}

function fail(token: number) {
  if (token !== playToken) return
  stop()
  ElMessage.error('发音加载失败，请检查网络后重试')
}

function play(accent: AccentKey) {
  const word = props.word.trim()
  if (!word) return
  stop()
  const token = ++playToken
  const accentType = ACCENTS.find((item) => item.key === accent)!.type
  const player = new Audio(voiceUrl(word, accentType))
  player.preload = 'auto'
  player.onended = () => {
    if (token === playToken) stop()
  }
  player.onerror = () => fail(token)
  audio = player
  active.value = { accent, phase: 'loading' }
  player.play().then(
    () => {
      if (token === playToken && active.value) {
        active.value = { accent, phase: 'playing' }
      }
    },
    () => fail(token),
  )
}

watch(
  () => props.word,
  () => stop(),
)

onBeforeUnmount(stop)

function isAccent(accent: AccentKey, phase: 'loading' | 'playing') {
  return active.value?.accent === accent && active.value.phase === phase
}
</script>

<template>
  <span
    class="word-pronunciation"
    :class="[`size-${size}`]"
    role="group"
    :aria-label="`${word} 发音`"
  >
    <button
      v-for="accent in ACCENTS"
      :key="accent.key"
      type="button"
      class="pronounce-btn"
      :class="{
        loading: isAccent(accent.key, 'loading'),
        playing: isAccent(accent.key, 'playing'),
      }"
      :disabled="!word.trim()"
      :title="accent.title"
      :aria-label="`${accent.title}：${word}`"
      :aria-pressed="active?.accent === accent.key"
      @click="play(accent.key)"
    >
      <el-icon :class="{ 'is-loading': isAccent(accent.key, 'loading') }">
        <Headset />
      </el-icon>
      {{ accent.label }}
    </button>
  </span>
</template>

<style scoped>
.word-pronunciation {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.pronounce-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 9px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--surface);
  color: var(--muted);
  font-size: 10px;
  font-weight: 600;
  line-height: 1.4;
  cursor: pointer;
  transition: 150ms ease;
}

.size-small .pronounce-btn {
  padding: 2px 7px;
  font-size: 9px;
}

.pronounce-btn .el-icon {
  font-size: 11px;
}

.size-small .pronounce-btn .el-icon {
  font-size: 10px;
}

.pronounce-btn:hover:not(:disabled) {
  border-color: var(--green-line);
  background: var(--green-3);
  color: var(--green);
}

.pronounce-btn.playing {
  border-color: var(--green-line);
  background: var(--green-3);
  color: var(--green);
}

.pronounce-btn:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}
</style>
