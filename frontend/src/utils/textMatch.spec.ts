import { describe, expect, it } from 'vitest'
import {
  findMatchInTextNode,
  findTextRange,
  findTextSegments,
  normalizeForMatch,
  wrapTextMatches,
} from './textMatch'

function renderArticle(html: string): HTMLElement {
  document.body.innerHTML = `<div id="article">${html}</div>`
  return document.getElementById('article') as HTMLElement
}

function marker(): HTMLElement {
  const span = document.createElement('span')
  span.className = 'note-mark'
  return span
}

function skipMarks(node: Text): boolean {
  return Boolean(node.parentElement?.closest('span.note-mark'))
}

describe('textMatch helpers', () => {
  it('collapses whitespace and maps typographic quotes', () => {
    expect(normalizeForMatch('  take\n  advantage   of  ')).toBe('take advantage of')
    expect(normalizeForMatch('don’t “ship” it')).toBe('don\'t "ship" it')
  })

  it('finds a match inside one text node with node-relative offsets', () => {
    const node = document.createTextNode('Teams take advantage of caching every day.')
    const match = findMatchInTextNode(node, 'take advantage of')
    expect(match).not.toBeNull()
    expect(node.nodeValue!.slice(match!.start, match!.end)).toBe('take advantage of')
  })

  it('matches across whitespace differences and spans', () => {
    const root = renderArticle(
      '<p>Teams take <span class="word-mark">advantage</span> of caching.</p>',
    )
    const range = findTextRange(root, 'take advantage of')
    expect(range).not.toBeNull()
    expect(range!.toString()).toBe('take advantage of')
  })

  it('matches text split by inline emphasis', () => {
    const root = renderArticle(
      '<p>The cache that was <em>invalidated</em> doubled the latency.</p>',
    )
    const range = findTextRange(root, 'that was invalidated doubled')
    expect(range).not.toBeNull()
    expect(range!.toString()).toBe('that was invalidated doubled')
  })

  it('matches a sentence split by inline emphasis and a soft line break', () => {
    const root = renderArticle(
      '<p>The cache that was <em>invalidated</em><br>doubled the latency.</p>',
    )
    const block = root.querySelector('p') as HTMLElement
    const matches = findTextSegments(block, 'was invalidated doubled')
    expect(matches).toHaveLength(1)
    expect(matches[0].length).toBe(3)
    const joined = matches[0].map((segment) => segment.node.nodeValue!.slice(segment.start, segment.end)).join('')
    expect(joined).toBe('was invalidateddoubled')
  })

  it('wraps a whole sentence across inline spans and <br> without losing text', () => {
    const root = renderArticle('<p>Teams take <em>advantage</em><br>of caching.</p>')
    const before = root.textContent
    const count = wrapTextMatches(root, 'take advantage of', marker)
    expect(count).toBe(3)
    expect(root.querySelectorAll('span.note-mark')).toHaveLength(3)
    expect(root.textContent).toBe(before)
  })

  it('wraps every occurrence of a short phrase', () => {
    const root = renderArticle('<p>Take advantage of it. Take advantage of them.</p>')
    expect(wrapTextMatches(root, 'take advantage of', marker)).toBe(2)
    expect(root.querySelectorAll('span.note-mark')).toHaveLength(2)
  })

  it('treats a block element as the root itself', () => {
    const root = renderArticle('<p id="target">Teams take advantage of caching.</p>')
    const block = root.querySelector('#target') as HTMLElement

    expect(findTextRange(block, 'take advantage of')).not.toBeNull()
    expect(wrapTextMatches(block, 'take advantage of', marker)).toBe(1)
    expect(block.querySelectorAll('span.note-mark')).toHaveLength(1)
  })

  it('never matches or wraps across an already marked span', () => {
    const root = renderArticle('<p>New <span class="note-mark">York</span> City is loud.</p>')
    const block = root.querySelector('p') as HTMLElement
    expect(findTextSegments(block, 'New York City', skipMarks)).toHaveLength(0)
    expect(findTextSegments(block, 'is loud', skipMarks)).toHaveLength(1)
    expect(wrapTextMatches(root, 'York City', marker, skipMarks)).toBe(0)
  })

  it('finds a range across a soft line break', () => {
    const root = renderArticle('<p>The cache that was<br>invalidated doubled.</p>')
    const range = findTextRange(root, 'was invalidated')
    expect(range).not.toBeNull()
    expect(range!.toString().replace(/\s+/g, '')).toBe('wasinvalidated')
    expect(range!.toString()).toContain('invalidated')
  })

  it('returns null when the text is no longer in the article', () => {
    const root = renderArticle('<p>A rewritten paragraph.</p>')
    expect(findTextRange(root, 'the original sentence')).toBeNull()
    expect(findMatchInTextNode(document.createTextNode('abc'), '')).toBeNull()
  })
})
