import { describe, expect, it } from 'vitest'
import {
  adjacentKnowledgeNodes,
  buildConceptSelectOptions,
  buildParentOptions,
  findConceptNode,
  flattenConceptTree,
} from './conceptTree'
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

  it('finds adjacent knowledge nodes in tree order and skips directories', () => {
    const root = sampleTree()
    root.children[0].children[0].children.push({
      id: 5,
      parentId: 3,
      nodeType: 'KNOWLEDGE',
      name: '过去时',
      sortOrder: 10,
      depth: 3,
      hasContent: true,
      children: [],
    })

    expect(adjacentKnowledgeNodes(root, 3)).toMatchObject({
      previous: null,
      next: { id: 5 },
    })
    expect(adjacentKnowledgeNodes(root, 5)).toMatchObject({
      previous: { id: 3 },
      next: { id: 4 },
    })
    expect(adjacentKnowledgeNodes(root, 4)).toMatchObject({
      previous: { id: 5 },
      next: null,
    })
    expect(adjacentKnowledgeNodes(root, 2)).toEqual({ previous: null, next: null })
    expect(adjacentKnowledgeNodes(root, 999)).toEqual({ previous: null, next: null })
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
