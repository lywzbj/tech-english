import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import DictionaryExtras from './DictionaryExtras.vue'

const extrasProps = {
  examTypes: ['IELTS'],
  wordForms: [{ name: '复数', value: 'apples' }],
  phrases: [{ phrase: 'apple pie', translations: ['苹果派'] }],
  synonyms: [{ pos: 'n.', translation: '苹果', words: ['fruit'] }],
}

const mountOptions = {
  global: {
    stubs: {
      'el-icon': { template: '<span class="el-icon"><slot /></span>' },
    },
  },
}

describe('DictionaryExtras', () => {
  it('keeps extras expanded by default in non-collapsible mode', () => {
    const wrapper = mount(DictionaryExtras, { ...mountOptions, props: extrasProps })

    expect(wrapper.findAll('.extras-toggle')).toHaveLength(0)
    expect(wrapper.text()).toContain('词形变化')
    expect(wrapper.find('.extras-exams').exists()).toBe(true)
    expect(wrapper.find('.extras-forms').exists()).toBe(true)
    expect(wrapper.find('.extras-phrases').exists()).toBe(true)
    expect(wrapper.find('.extras-synonyms').exists()).toBe(true)
  })

  it('collapses all sections until their header is clicked', async () => {
    const wrapper = mount(DictionaryExtras, {
      ...mountOptions,
      props: { ...extrasProps, collapsible: true },
    })

    const toggles = wrapper.findAll('.extras-toggle')
    expect(toggles).toHaveLength(4)
    expect(wrapper.find('.extras-exams').exists()).toBe(false)
    expect(wrapper.find('.extras-forms').exists()).toBe(false)
    expect(wrapper.find('.extras-phrases').exists()).toBe(false)
    expect(wrapper.find('.extras-synonyms').exists()).toBe(false)

    const formsToggle = toggles[1]
    await formsToggle.trigger('click')
    expect(formsToggle.attributes('aria-expanded')).toBe('true')
    expect(wrapper.find('.extras-forms').exists()).toBe(true)
    expect(wrapper.find('.extras-phrases').exists()).toBe(false)

    await formsToggle.trigger('click')
    expect(formsToggle.attributes('aria-expanded')).toBe('false')
    expect(wrapper.find('.extras-forms').exists()).toBe(false)
  })
})
