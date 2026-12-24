import type { ConceptTreeNode } from '@/types/api'

/** Depth-first flattening in the same order the left tree renders nodes. */
export function flattenConceptTree(root: ConceptTreeNode): ConceptTreeNode[] {
  const result: ConceptTreeNode[] = []
  const walk = (node: ConceptTreeNode) => {
    result.push(node)
    node.children.forEach(walk)
  }
  walk(root)
  return result
}

export function findConceptNode(root: ConceptTreeNode, id: number): ConceptTreeNode | null {
  if (root.id === id) return root
  for (const child of root.children) {
    const found = findConceptNode(child, id)
    if (found) return found
  }
  return null
}

export interface AdjacentConceptNodes {
  previous: ConceptTreeNode | null
  next: ConceptTreeNode | null
}

/**
 * Previous / next KNOWLEDGE node in the same depth-first order the left tree
 * renders, skipping ROOT and DIRECTORY nodes that have no lecture page.
 */
export function adjacentKnowledgeNodes(
  root: ConceptTreeNode,
  currentId: number,
): AdjacentConceptNodes {
  const knowledgeNodes = flattenConceptTree(root).filter(
    (node) => node.nodeType === 'KNOWLEDGE',
  )
  const index = knowledgeNodes.findIndex((node) => node.id === currentId)
  if (index < 0) return { previous: null, next: null }
  return {
    previous: index > 0 ? knowledgeNodes[index - 1] : null,
    next: index < knowledgeNodes.length - 1 ? knowledgeNodes[index + 1] : null,
  }
}

export interface ConceptParentOption {
  id: number
  name: string
  nodeType: ConceptTreeNode['nodeType']
  children: ConceptParentOption[]
}

/**
 * Options for the "上级节点" tree-select. Passing excludeId removes that node
 * and its whole subtree, so an edit can never make a node its own ancestor.
 * The root stays selectable for top-level nodes.
 */
export function buildParentOptions(root: ConceptTreeNode, excludeId?: number): ConceptParentOption[] {
  const walk = (node: ConceptTreeNode): ConceptParentOption | null => {
    if (node.id === excludeId) return null
    const children = node.children
      .map(walk)
      .filter((child): child is ConceptParentOption => child !== null)
    return { id: node.id, name: node.name, nodeType: node.nodeType, children }
  }
  const option = walk(root)
  return option ? [option] : []
}

export interface ConceptSelectOption {
  id: number
  name: string
  nodeType: ConceptTreeNode['nodeType']
  /** 只有知识节点可作为试卷来源，根节点和目录仅用于展开导航。 */
  disabled: boolean
  children: ConceptSelectOption[]
}

/** Options for the exam paper's "来源概念知识点" tree-select. */
export function buildConceptSelectOptions(root: ConceptTreeNode): ConceptSelectOption[] {
  const walk = (node: ConceptTreeNode): ConceptSelectOption => ({
    id: node.id,
    name: node.name,
    nodeType: node.nodeType,
    disabled: node.nodeType !== 'KNOWLEDGE',
    children: node.children.map(walk),
  })
  return [walk(root)]
}
