import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { ElMessage } from 'element-plus'
import WordPronunciation from './WordPronunciation.vue'

class FakeAudio {
  src: string
  preload = ''
  onended: (() => void) | null = null
  onerror: (() => void) | null = null
  paused = true
  play = vi.fn(() => {
    this.paused = false
    return Promise.resolve()
  })
  pause = vi.fn(() => {
    this.paused = true
  })

  constructor(src: string) {
    this.src = src
  }
}

let audios: FakeAudio[] = []

function mountComponent(word = 'hello') {
  return mount(WordPronunciation, {
    props: { word },
    global: {
      stubs: {
        'el-icon': { template: '<span class="el-icon"><slot /></span>' },
      },
    },
  })
}

function lastAudio(): FakeAudio {
  return audios[audios.length - 1]
}

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
  audios = []
})

describe('WordPronunciation', () => {
  it('renders UK and US pronunciation buttons', () => {
    vi.stubGlobal(
      'Audio',
      vi.fn((src: string) => {
        const audio = new FakeAudio(src)
        audios.push(audio)
        return audio
      }),
    )
    const wrapper = mountComponent()

    const buttons = wrapper.findAll('.pronounce-btn')
    expect(buttons).toHaveLength(2)
    expect(buttons[0].text()).toContain('英音')
    expect(buttons[1].text()).toContain('美音')
    expect(buttons[0].attributes('title')).toBe('播放英式发音')
    expect(buttons[1].attributes('title')).toBe('播放美式发音')
    expect(audios).toHaveLength(0)
  })

  it('plays UK and US audio through Youdao dictvoice with the matching type', async () => {
    vi.stubGlobal(
      'Audio',
      vi.fn((src: string) => {
        const audio = new FakeAudio(src)
        audios.push(audio)
        return audio
      }),
    )
    const wrapper = mountComponent('hello world')
    const buttons = wrapper.findAll('.pronounce-btn')

    await buttons[0].trigger('click')
    await flushPromises()
    expect(vi.mocked(Audio)).toHaveBeenCalledWith(
      'https://dict.youdao.com/dictvoice?audio=hello%20world&type=1',
    )
    expect(audios[0].play).toHaveBeenCalledTimes(1)
    expect(buttons[0].classes()).toContain('playing')
    expect(buttons[1].classes()).not.toContain('playing')

    await buttons[1].trigger('click')
    await flushPromises()
    expect(audios[0].pause).toHaveBeenCalledTimes(1)
    expect(audios[1].src).toBe(
      'https://dict.youdao.com/dictvoice?audio=hello%20world&type=2',
    )
    expect(buttons[0].classes()).not.toContain('playing')
    expect(buttons[1].classes()).toContain('playing')

    lastAudio().onended?.()
    await flushPromises()
    expect(buttons[1].classes()).not.toContain('playing')
  })

  it('shows a readable error and clears playing state when audio fails', async () => {
    const errorSpy = vi.spyOn(ElMessage, 'error').mockImplementation(
      () => ({ close: () => {} }) as never,
    )
    vi.stubGlobal(
      'Audio',
      vi.fn((src: string) => {
        const audio = new FakeAudio(src)
        audio.play = vi.fn(() => Promise.reject(new Error('network')))
        audios.push(audio)
        return audio
      }),
    )
    const wrapper = mountComponent()
    const ukButton = wrapper.find('.pronounce-btn')

    await ukButton.trigger('click')
    await flushPromises()

    expect(errorSpy).toHaveBeenCalledWith('发音加载失败，请检查网络后重试')
    expect(ukButton.classes()).not.toContain('loading')
    expect(ukButton.classes()).not.toContain('playing')
  })

  it('stops current audio when the word changes', async () => {
    vi.stubGlobal(
      'Audio',
      vi.fn((src: string) => {
        const audio = new FakeAudio(src)
        audios.push(audio)
        return audio
      }),
    )
    const wrapper = mountComponent('hello')
    const ukButton = wrapper.find('.pronounce-btn')

    await ukButton.trigger('click')
    await flushPromises()
    expect(ukButton.classes()).toContain('playing')

    await wrapper.setProps({ word: 'world' })
    expect(audios[0].pause).toHaveBeenCalledTimes(1)
    expect(ukButton.classes()).not.toContain('playing')

    await ukButton.trigger('click')
    await flushPromises()
    expect(lastAudio().src).toContain('audio=world&type=1')
  })
})
