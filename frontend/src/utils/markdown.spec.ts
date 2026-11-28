import { describe, expect, it } from 'vitest'
import { extractToc, renderMarkdown } from './markdown'

describe('markdown helpers', () => {
  it('extracts h2 and h3 headings while ignoring code fences', () => {
    const toc = extractToc(`
# Title
## Why it matters
### A smaller point

\`\`\`md
## Not a heading
\`\`\`
`)
    expect(toc).toEqual([
      { id: 'h-why-it-matters', text: 'Why it matters', level: 2 },
      { id: 'h-a-smaller-point', text: 'A smaller point', level: 3 },
    ])
  })

  it('aligns toc ids with rendered anchors for links and duplicate headings', () => {
    const source = `
## [API design](https://example.com/api)
## Errors
## Errors
`
    const toc = extractToc(source)
    expect(toc).toEqual([
      { id: 'h-api-design', text: 'API design', level: 2 },
      { id: 'h-errors', text: 'Errors', level: 2 },
      { id: 'h-errors-1', text: 'Errors', level: 2 },
    ])

    const html = renderMarkdown(source)
    for (const item of toc) {
      expect(html).toContain(`id="${item.id}"`)
    }
  })

  it('does not render raw script tags', () => {
    const html = renderMarkdown('<script>alert("x")</script>\n\n## Safe heading')
    expect(html).not.toContain('<script')
    expect(html).toContain('h-safe-heading')
  })

  it('highlights known code languages', () => {
    const html = renderMarkdown('```java\npublic class App {}\n```')
    expect(html).toContain('hljs-keyword')
    expect(html).toContain('public')
  })
})
