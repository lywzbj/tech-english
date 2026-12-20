import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import DictionarySenses from './DictionarySenses.vue'

describe('DictionarySenses', () => {
  it('renders numbered senses with parsed POS badges', () => {
    const wrapper = mount(DictionarySenses, {
      props: {
        senses: [
          { index: 0, text: 'n. 苹果；苹果树' },
          { index: 1, text: 'vt./vi. 部署；展开' },
          { index: 2, text: 'No part of speech' },
        ],
      },
    })

    const items = wrapper.findAll('.sense-item')
    expect(items).toHaveLength(3)
    expect(items[0].find('.sense-index').text()).toBe('1')
    expect(items[0].find('.sense-pos').text()).toBe('n.')
    expect(items[0].find('.sense-body p').text()).toBe('苹果；苹果树')
    expect(items[1].find('.sense-pos').text()).toBe('vt./vi.')
    expect(items[2].find('.sense-pos').exists()).toBe(false)
    expect(items[2].find('.sense-body p').text()).toBe('No part of speech')
  })
})
