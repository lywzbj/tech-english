import { beforeEach, describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import DisplaySettingsView from './DisplaySettingsView.vue'
import {
  ANSWER_FONT_STORAGE_KEY,
  useAnswerFontSize,
} from '@/composables/useAnswerFontSize'

const sliderStub = {
  name: 'ElSlider',
  props: ['modelValue', 'min', 'max', 'step', 'showTooltip'],
  emits: ['update:modelValue'],
  template:
    '<div class="slider-stub" :data-value="modelValue" :data-min="min" :data-max="max" :data-step="step" />',
}

const mountOptions = {
  global: {
    stubs: {
      'el-slider': sliderStub,
      'el-button': {
        emits: ['click'],
        template: '<button class="el-button" @click="$emit(\'click\')"><slot /></button>',
      },
      'el-radio-group': { template: '<div><slot /></div>' },
      'el-radio': { template: '<label><slot /></label>' },
      'el-input': { template: '<input />' },
    },
  },
}

describe('DisplaySettingsView', () => {
  beforeEach(() => {
    localStorage.clear()
    useAnswerFontSize().reset()
  })

  it('renders the slider bounds, scale labels and live preview', () => {
    const wrapper = mount(DisplaySettingsView, mountOptions)
    const slider = wrapper.find('.slider-stub')

    expect(slider.attributes('data-min')).toBe('14')
    expect(slider.attributes('data-max')).toBe('24')
    expect(slider.attributes('data-step')).toBe('1')
    expect(slider.attributes('data-value')).toBe('17')
    expect(wrapper.text()).toContain('14px · 小')
    expect(wrapper.text()).toContain('17px · 标准')
    expect(wrapper.text()).toContain('24px · 特大')
    expect(wrapper.find('.preview-panel.answer-reader').text()).toContain(
      'A database transaction',
    )
  })

  it('updates and persists the size when the slider changes, and resets it', async () => {
    const wrapper = mount(DisplaySettingsView, mountOptions)

    await wrapper.findComponent(sliderStub).vm.$emit('update:modelValue', 21)

    expect(wrapper.text()).toContain('21px')
    expect(wrapper.find('.slider-scale .active').text()).toContain('21px · 大')
    expect(localStorage.getItem(ANSWER_FONT_STORAGE_KEY)).toBe('21')
    expect(document.documentElement.style.getPropertyValue('--answer-font-size')).toBe('21px')

    await wrapper.find('.el-button').trigger('click')

    expect(wrapper.text()).toContain('17px')
    expect(localStorage.getItem(ANSWER_FONT_STORAGE_KEY)).toBe('17')
    expect(document.documentElement.style.getPropertyValue('--answer-font-size')).toBe('17px')
  })
})
