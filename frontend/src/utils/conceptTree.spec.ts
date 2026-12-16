import { describe, expect, it } from 'vitest'
import { buildConceptSelectOptions, buildParentOptions, findConceptNode, flattenConceptTree } from './conceptTree'
import type { ConceptTreeNode } from '@/types/api'

function sampleTree(): ConceptTreeNode {
  return {
    id: 1,
    nodeType: 'ROOT',
    name: '根目录',
    sortOrder: 0,
    depth: 0,
    hasContent: false,
    children: [
      {
        id: 2,
        parentId: 1,
        nodeType: 'DIRECTORY',
        name: '英语',
        sortOrder: 10,
        depth: 1,
        hasContent: false,
        children: [
          {
            id: 3,
            parentId: 2,
            nodeType: 'KNOWLEDGE',
            name: '时态',
            sortOrder: 10,
            depth: 2,
            hasContent: true,
            children: [],
          },
        ],
      },
      {
        id: 4,
        parentId: 1,
        nodeType: 'KNOWLEDGE',
        name: '计算机网络',
        sortOrder: 20,
        depth: 1,
        hasContent: true,
        children: [],
      },
    ],
  }
}

describe('concept tree helpers', () => {
  it('flattens nodes depth-first', () => {
    expect(flattenConceptTree(sampleTree()).map((node) => node.id)).toEqual([1, 2, 3, 4])
  })

  it('finds a nested node by id', () => {
    expect(findConceptNode(sampleTree(), 3)?.name).toBe('时态')
    expect(findConceptNode(sampleTree(), 999)).toBeNull()
  })

  it('excludes a node and its descendants from parent options', () => {
    const options = buildParentOptions(sampleTree(), 2)
    expect(options).toHaveLength(1)
    expect(options[0].id).toBe(1)
    expect(options[0].children.map((node) => node.id)).toEqual([4])
  })

  it('keeps every node when nothing is excluded', () => {
    const options = buildParentOptions(sampleTree())
    expect(options[0].children.map((node) => node.name)).toEqual(['英语', '计算机网络'])
  })

  it('enables only knowledge nodes for the exam source selector', () => {
    const options = buildConceptSelectOptions(sampleTree())
    expect(options[0].disabled).toBe(true)
    expect(options[0].children[0].disabled).toBe(true)
    expect(options[0].children[0].children[0].disabled).toBe(false)
    expect(options[0].children[1].disabled).toBe(false)
  })
})
