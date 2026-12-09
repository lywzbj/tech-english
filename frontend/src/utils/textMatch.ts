/**
 * Text matching for reading notes.
 *
 * The stored `selectedText` comes from the rendered DOM (so typographic quotes
 * may appear) and may contain the whitespace of a multi-line selection. Before
 * hashing (backend), highlighting and jump-to-note matching, both sides go
 * through the same normalisation: collapse whitespace and map the typographer's
 * curly quotes back to ASCII.
 */
export function normalizeForMatch(text: string): string {
  return (text || '')
    .replace(/[‘’]/g, "'")
    .replace(/[“”]/g, '"')
    .replace(/\s+/g, ' ')
    .trim()
}

/**
 * Normalise `raw` and keep, for every character kept in the result, the value
 * the caller supplied at that source position. Leading/trailing whitespace is
 * dropped and every whitespace run collapses to one space.
 */
function normalizeWithMap<T>(raw: string, positions: T[]): { text: string; map: T[] } {
  let text = ''
  const map: T[] = []
  let pendingSpace = false
  let pendingPosition = 0
  for (let i = 0; i < raw.length; i++) {
    let ch = raw[i]
    if (ch === '‘' || ch === '’') ch = "'"
    else if (ch === '“' || ch === '”') ch = '"'
    if (/\s/.test(ch)) {
      if (text.length > 0) {
        pendingSpace = true
        // Map the collapsed space to the *last* whitespace character so a
        // match segment keeps the space with the words before it. Mapping it
        // forward would leave a visual gap at every word boundary.
        pendingPosition = i
      }
      continue
    }
    if (pendingSpace) {
      text += ' '
      map.push(positions[pendingPosition])
      pendingSpace = false
    }
    text += ch
    map.push(positions[i])
  }
  return { text, map }
}

export interface MatchOffsets {
  /** Offsets into `node.nodeValue`, inclusive start and exclusive end. */
  start: number
  end: number
}

/**
 * Finds the first case-insensitive occurrence of `query` inside one text node.
 * Returns offsets relative to the node so callers can splitText() around them.
 */
export function findMatchInTextNode(node: Text, query: string): MatchOffsets | null {
  const value = node.nodeValue ?? ''
  const target = normalizeForMatch(query).toLowerCase()
  if (!value || !target) return null
  const positions = Array.from({ length: value.length }, (_, index) => index)
  const { text, map } = normalizeWithMap(value, positions)
  const index = text.toLowerCase().indexOf(target)
  if (index < 0) return null
  return { start: map[index], end: map[index + target.length - 1] + 1 }
}

/** One matched run inside a single text node; `end` is exclusive. */
export interface TextSegment {
  node: Text
  start: number
  end: number
}

interface TextPosition {
  node: Text
  offset: number
}

interface BlockText {
  /** Normalised (whitespace-collapsed, quote-mapped) text of the block. */
  text: string
  /** Source position of every character in `text`. */
  positions: TextPosition[]
}

export const BLOCK_SELECTOR = 'p, li, h1, h2, h3, h4, h5, h6, blockquote, pre, td, th'

/**
 * Top-level blocks under `root`. A `<p>` nested in a `<li>` is covered by the
 * list item's map, so the same text is never measured (or wrapped) twice. When
 * `root` itself is a block (the concept page scopes wrapping to one paragraph),
 * it is the only block in scope.
 */
function topLevelBlocks(root: Element): Element[] {
  const blocks = Array.from(root.querySelectorAll(BLOCK_SELECTOR))
  if (root.matches(BLOCK_SELECTOR)) {
    blocks.unshift(root)
  }
  return blocks.filter((block) => {
    const ancestor = block.parentElement?.closest(BLOCK_SELECTOR)
    return !ancestor || !root.contains(ancestor)
  })
}

/**
 * Builds the normalised text of one block plus a position map back to its text
 * nodes. `<br>` counts as a newline, so a sentence split by a soft line break
 * (markdown `breaks: true`) still matches. Text rejected by `skip` becomes a
 * hard separator: no query can match across it, which also stops a short note
 * from being re-wrapped inside a longer note that was already marked.
 */
function buildBlockText(block: Element, skip?: (node: Text) => boolean): BlockText {
  const positions: TextPosition[] = []
  let raw = ''
  let last: TextPosition | null = null
  const walker = document.createTreeWalker(block, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT)
  let current: Node | null
  while ((current = walker.nextNode())) {
    if (current.nodeType === Node.ELEMENT_NODE) {
      if ((current as Element).tagName === 'BR' && last) {
        raw += '\n'
        positions.push(last)
      }
      continue
    }
    const node = current as Text
    const value = node.nodeValue ?? ''
    if (!value) continue
    if (skip?.(node)) {
      raw += '\u0000'
      positions.push({ node, offset: 0 })
      continue
    }
    for (let i = 0; i < value.length; i++) {
      raw += value[i]
      positions.push({ node, offset: i })
    }
    last = { node, offset: value.length }
  }
  const { text, map } = normalizeWithMap(raw, positions)
  return { text, positions: map }
}

/**
 * Finds every occurrence of `query` in one block, tolerating inline spans
 * (emphasis, links, word marks) and `<br>` soft breaks. Each match is returned
 * as one segment per text node, in document order.
 */
export function findTextSegments(
  block: Element,
  query: string,
  skip?: (node: Text) => boolean,
): TextSegment[][] {
  const target = normalizeForMatch(query).toLowerCase()
  if (!target) return []
  const { text, positions } = buildBlockText(block, skip)
  if (!text) return []
  const haystack = text.toLowerCase()
  const matches: TextSegment[][] = []
  let from = 0
  for (;;) {
    const index = haystack.indexOf(target, from)
    if (index < 0) break
    const segments: TextSegment[] = []
    for (let i = index; i < index + target.length; i++) {
      const position = positions[i]
      if (!position) continue
      const segment = segments[segments.length - 1]
      if (segment && segment.node === position.node) {
        segment.end = Math.max(segment.end, position.offset + 1)
      } else {
        segments.push({ node: position.node, start: position.offset, end: position.offset + 1 })
      }
    }
    const usable = segments.filter((segment) => {
      const length = segment.node.nodeValue?.length ?? 0
      segment.start = Math.max(0, Math.min(segment.start, length))
      segment.end = Math.max(segment.start, Math.min(segment.end, length))
      return segment.end > segment.start
    })
    if (usable.length) matches.push(usable)
    from = index + target.length
  }
  return matches
}

/**
 * Wraps every occurrence of `query` under `root` in an element created by
 * `createMark`. A match that spans inline elements becomes several adjacent
 * marks, so this works for whole sentences, not just text inside one node.
 * Segments are wrapped right-to-left, which keeps earlier offsets valid.
 * Returns the number of text-node segments marked.
 */
export function wrapTextMatches(
  root: Element,
  query: string,
  createMark: () => HTMLElement,
  skip?: (node: Text) => boolean,
): number {
  let wrapped = 0
  for (const block of topLevelBlocks(root)) {
    const matches = findTextSegments(block, query, skip)
    for (let m = matches.length - 1; m >= 0; m--) {
      const segments = matches[m]
      for (let s = segments.length - 1; s >= 0; s--) {
        const { node, start, end } = segments[s]
        let target = node
        if (start > 0) target = target.splitText(start)
        if (end - start < (target.nodeValue?.length ?? 0)) target.splitText(end - start)
        if (!target.nodeValue) continue
        const mark = createMark()
        target.parentNode?.replaceChild(mark, target)
        mark.appendChild(target)
        wrapped += 1
      }
    }
  }
  return wrapped
}

/**
 * 从选中所在的块文本里抠出包含该词的原句（取不到就退化为整块文本）。
 * 收生词时作为例句：做题页、阅读页都用这一份逻辑，保证入库口径一致。
 */
export function sentenceWithWord(blockText: string, word: string, maxLength = 300): string {
  const block = normalizeForMatch(blockText)
  const sentences = block.split(/(?<=[.!?])\s+/)
  const hit = sentences.find((sentence) => sentence.toLowerCase().includes(word.toLowerCase()))
  return (hit ?? block).trim().slice(0, maxLength)
}

/**
 * Locates `query` across the block elements under `root`, tolerating inline
 * spans (word marks, emphasis) and `<br>` breaks. Used by the jump-to-note
 * action; text inside existing note marks is included so already-highlighted
 * notes can still be found.
 */
export function findTextRange(root: HTMLElement, query: string): Range | null {
  const target = normalizeForMatch(query).toLowerCase()
  if (!target) return null
  for (const block of topLevelBlocks(root)) {
    const { text, positions } = buildBlockText(block)
    const index = text.toLowerCase().indexOf(target)
    if (index < 0) continue
    const start = positions[index]
    const last = positions[index + target.length - 1]
    if (!start || !last) continue
    const range = document.createRange()
    range.setStart(start.node, start.offset)
    const endLength = last.node.nodeValue?.length ?? 0
    range.setEnd(last.node, Math.min(last.offset + 1, endLength))
    return range
  }
  return null
}
