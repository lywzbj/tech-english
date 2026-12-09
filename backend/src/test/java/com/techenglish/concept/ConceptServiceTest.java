package com.techenglish.concept;

import com.techenglish.common.ApiException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Concept-tree contract: the root is protected, sibling names share one
 * namespace, knowledge nodes require material, moving rebuilds descendant
 * paths/depths, and deletion is leaf-only.
 */
class ConceptServiceTest {

    private static final long ROOT_ID = 1L;

    private final ConceptNodeRepository nodeRepository = mock(ConceptNodeRepository.class);
    private final ConceptService service = new ConceptService(nodeRepository);

    private ConceptNode root() {
        ConceptNode node = new ConceptNode();
        node.setId(ROOT_ID);
        node.setNodeType(ConceptNodeType.ROOT);
        node.setName("根目录");
        node.setPath("/");
        node.setDepth(0);
        node.setSortOrder(0);
        return node;
    }

    private ConceptNode node(long id, Long parentId, ConceptNodeType type, String name,
                             String path, int depth, int sortOrder) {
        ConceptNode node = new ConceptNode();
        node.setId(id);
        node.setParentId(parentId);
        node.setNodeType(type);
        node.setName(name);
        node.setPath(path);
        node.setDepth(depth);
        node.setSortOrder(sortOrder);
        return node;
    }

    private void stubRoot() {
        when(nodeRepository.findFirstByNodeType(ConceptNodeType.ROOT)).thenReturn(Optional.of(root()));
    }

    private void stubSaveEcho() {
        when(nodeRepository.save(any(ConceptNode.class))).thenAnswer(invocation -> {
            ConceptNode saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(10L);
            }
            return saved;
        });
    }

    @Test
    void createDirectoryAtRootUsesRootPathDepthAndSort() {
        stubRoot();
        when(nodeRepository.existsByParentIdAndNameIgnoreCase(ROOT_ID, "英语")).thenReturn(false);
        when(nodeRepository.findFirstByParentIdOrderBySortOrderDescIdDesc(ROOT_ID)).thenReturn(Optional.empty());
        stubSaveEcho();

        ConceptDtos.NodeDetail result = service.createDirectory(
                new ConceptDtos.DirectoryCreateRequest(null, "  英语  "));

        assertThat(result.id()).isEqualTo(10L);
        assertThat(result.parentId()).isEqualTo(ROOT_ID);
        assertThat(result.nodeType()).isEqualTo(ConceptNodeType.DIRECTORY);
        assertThat(result.name()).isEqualTo("英语");
        assertThat(result.contentMd()).isNull();
        assertThat(result.depth()).isEqualTo(1);

        org.mockito.ArgumentCaptor<ConceptNode> captor =
                org.mockito.ArgumentCaptor.forClass(ConceptNode.class);
        verify(nodeRepository).save(captor.capture());
        ConceptNode saved = captor.getValue();
        assertThat(saved.getPath()).isEqualTo("/1/");
        assertThat(saved.getDepth()).isEqualTo(1);
        assertThat(saved.getSortOrder()).isEqualTo(10);
        assertThat(saved.getContentMd()).isNull();
    }

    @Test
    void createDirectoryRejectsDuplicateSiblingNameCaseInsensitive() {
        stubRoot();
        when(nodeRepository.existsByParentIdAndNameIgnoreCase(ROOT_ID, "英语")).thenReturn(true);

        assertThatThrownBy(() -> service.createDirectory(
                new ConceptDtos.DirectoryCreateRequest(null, "英语")))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        assertThat(ex.getCode()).isEqualTo("CONCEPT_NAME_TAKEN"));
        verify(nodeRepository, never()).save(any(ConceptNode.class));
    }

    @Test
    void createKnowledgeRequiresContent() {
        stubRoot();
        when(nodeRepository.existsByParentIdAndNameIgnoreCase(ROOT_ID, "一般现在时")).thenReturn(false);

        assertThatThrownBy(() -> service.createNode(
                new ConceptDtos.NodeCreateRequest(null, "一般现在时", null, "   ")))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        assertThat(ex.getCode()).isEqualTo("CONCEPT_CONTENT_REQUIRED"));
        verify(nodeRepository, never()).save(any(ConceptNode.class));
    }

    @Test
    void createKnowledgeRejectsSummaryOverLimit() {
        stubRoot();
        when(nodeRepository.existsByParentIdAndNameIgnoreCase(ROOT_ID, "一般现在时")).thenReturn(false);

        assertThatThrownBy(() -> service.createNode(
                new ConceptDtos.NodeCreateRequest(null, "一般现在时", "x".repeat(501), "正文")))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        assertThat(ex.getCode()).isEqualTo("CONCEPT_SUMMARY_TOO_LONG"));
        verify(nodeRepository, never()).save(any(ConceptNode.class));
    }

    @Test
    void createKnowledgeNormalizesNameAndKeepsMarkdown() {
        stubRoot();
        when(nodeRepository.existsByParentIdAndNameIgnoreCase(ROOT_ID, "一般 现在时")).thenReturn(false);
        when(nodeRepository.findFirstByParentIdOrderBySortOrderDescIdDesc(ROOT_ID))
                .thenReturn(Optional.of(node(2, ROOT_ID, ConceptNodeType.DIRECTORY, "旧节点", "/1/", 1, 20)));
        stubSaveEcho();

        ConceptDtos.NodeDetail result = service.createNode(
                new ConceptDtos.NodeCreateRequest(
                        null, "  一般\t现在时  ", "  一般现在时的\n基础用法  ", "## 规则\n\n正文"));

        assertThat(result.name()).isEqualTo("一般 现在时");
        assertThat(result.summary()).isEqualTo("一般现在时的\n基础用法");
        assertThat(result.contentMd()).isEqualTo("## 规则\n\n正文");
        org.mockito.ArgumentCaptor<ConceptNode> captor =
                org.mockito.ArgumentCaptor.forClass(ConceptNode.class);
        verify(nodeRepository).save(captor.capture());
        assertThat(captor.getValue().getSortOrder()).isEqualTo(30);
    }

    @Test
    void createKnowledgeTreatsBlankSummaryAsNull() {
        stubRoot();
        when(nodeRepository.existsByParentIdAndNameIgnoreCase(ROOT_ID, "音标")).thenReturn(false);
        when(nodeRepository.findFirstByParentIdOrderBySortOrderDescIdDesc(ROOT_ID))
                .thenReturn(Optional.empty());
        stubSaveEcho();

        ConceptDtos.NodeDetail result = service.createNode(
                new ConceptDtos.NodeCreateRequest(null, "音标", "   ", "正文"));

        assertThat(result.summary()).isNull();
    }

    @Test
    void updateMovesSubtreeAndRebuildsPathsAndDepths() {
        ConceptNode moving = node(5, ROOT_ID, ConceptNodeType.KNOWLEDGE, "时态", "/1/", 1, 10);
        moving.setContentMd("old");
        ConceptNode newParent = node(7, ROOT_ID, ConceptNodeType.DIRECTORY, "英语", "/1/", 1, 20);
        ConceptNode child = node(9, 5L, ConceptNodeType.KNOWLEDGE, "一般现在时", "/1/5/", 2, 10);
        ConceptNode grandchild = node(12, 9L, ConceptNodeType.KNOWLEDGE, "第三人称", "/1/5/9/", 3, 10);

        when(nodeRepository.findById(5L)).thenReturn(Optional.of(moving));
        when(nodeRepository.findById(7L)).thenReturn(Optional.of(newParent));
        when(nodeRepository.existsByParentIdAndNameIgnoreCaseAndIdNot(7L, "时态", 5L)).thenReturn(false);
        when(nodeRepository.findByPathStartingWithOrderByPathAsc("/1/5/"))
                .thenReturn(List.of(child, grandchild));
        when(nodeRepository.findFirstByParentIdOrderBySortOrderDescIdDesc(7L)).thenReturn(Optional.empty());
        stubSaveEcho();

        ConceptDtos.NodeDetail result = service.updateNode(5L,
                new ConceptDtos.NodeUpdateRequest(7L, "时态", " 时态的概要 ", "new content"));

        assertThat(result.parentId()).isEqualTo(7L);
        assertThat(result.contentMd()).isEqualTo("new content");
        assertThat(moving.getParentId()).isEqualTo(7L);
        assertThat(moving.getPath()).isEqualTo("/1/7/");
        assertThat(moving.getDepth()).isEqualTo(2);
        assertThat(moving.getSortOrder()).isEqualTo(10);
        assertThat(child.getPath()).isEqualTo("/1/7/5/");
        assertThat(child.getDepth()).isEqualTo(3);
        assertThat(grandchild.getPath()).isEqualTo("/1/7/5/9/");
        assertThat(grandchild.getDepth()).isEqualTo(4);
        verify(nodeRepository).saveAll(List.of(child, grandchild));
    }

    @Test
    void updateRejectsMoveIntoOwnDescendant() {
        ConceptNode moving = node(5, ROOT_ID, ConceptNodeType.DIRECTORY, "时态", "/1/", 1, 10);
        ConceptNode descendant = node(9, 5L, ConceptNodeType.DIRECTORY, "一般现在时", "/1/5/", 2, 10);

        when(nodeRepository.findById(5L)).thenReturn(Optional.of(moving));
        when(nodeRepository.findById(9L)).thenReturn(Optional.of(descendant));

        assertThatThrownBy(() -> service.updateNode(5L,
                new ConceptDtos.NodeUpdateRequest(9L, "时态", null, "new content")))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        assertThat(ex.getCode()).isEqualTo("CONCEPT_CYCLE"));
        verify(nodeRepository, never()).save(any(ConceptNode.class));
    }

    @Test
    void updateDirectoryClearsSummaryAndContent() {
        ConceptNode directory = node(5, ROOT_ID, ConceptNodeType.DIRECTORY, "旧目录", "/1/", 1, 10);
        directory.setSummary("旧摘要");
        directory.setContentMd("旧讲义");
        stubRoot();
        when(nodeRepository.findById(5L)).thenReturn(Optional.of(directory));
        when(nodeRepository.existsByParentIdAndNameIgnoreCaseAndIdNot(ROOT_ID, "新目录", 5L))
                .thenReturn(false);
        stubSaveEcho();

        ConceptDtos.NodeDetail result = service.updateNode(5L,
                new ConceptDtos.NodeUpdateRequest(null, "新目录", "新摘要", "新讲义"));

        assertThat(result.nodeType()).isEqualTo(ConceptNodeType.DIRECTORY);
        assertThat(result.name()).isEqualTo("新目录");
        assertThat(result.summary()).isNull();
        assertThat(result.contentMd()).isNull();
    }

    @Test
    void updateRejectsRoot() {
        when(nodeRepository.findById(ROOT_ID)).thenReturn(Optional.of(root()));

        assertThatThrownBy(() -> service.updateNode(ROOT_ID,
                new ConceptDtos.NodeUpdateRequest(null, "新名字", null, null)))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        assertThat(ex.getCode()).isEqualTo("CONCEPT_ROOT_PROTECTED"));
        verify(nodeRepository, never()).save(any(ConceptNode.class));
    }

    @Test
    void deleteRejectsRoot() {
        when(nodeRepository.findById(ROOT_ID)).thenReturn(Optional.of(root()));

        assertThatThrownBy(() -> service.deleteNode(ROOT_ID))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        assertThat(ex.getCode()).isEqualTo("CONCEPT_ROOT_PROTECTED"));
        verify(nodeRepository, never()).delete(any(ConceptNode.class));
    }

    @Test
    void deleteRejectsNodeWithChildren() {
        ConceptNode directory = node(2, ROOT_ID, ConceptNodeType.DIRECTORY, "英语", "/1/", 1, 10);
        when(nodeRepository.findById(2L)).thenReturn(Optional.of(directory));
        when(nodeRepository.countByParentId(2L)).thenReturn(1L);

        assertThatThrownBy(() -> service.deleteNode(2L))
                .isInstanceOfSatisfying(ApiException.class, ex ->
                        assertThat(ex.getCode()).isEqualTo("CONCEPT_HAS_CHILDREN"));
        verify(nodeRepository, never()).delete(any(ConceptNode.class));
    }

    @Test
    void deleteLeafIsPhysicalDelete() {
        ConceptNode leaf = node(3, 2L, ConceptNodeType.DIRECTORY, "时态", "/1/2/", 2, 10);
        when(nodeRepository.findById(3L)).thenReturn(Optional.of(leaf));
        when(nodeRepository.countByParentId(3L)).thenReturn(0L);

        service.deleteNode(3L);

        verify(nodeRepository).delete(leaf);
    }

    @Test
    void treeBuildsNestedHierarchyInSortOrder() {
        ConceptNode root = root();
        ConceptNode directory = node(2, ROOT_ID, ConceptNodeType.DIRECTORY, "英语", "/1/", 1, 20);
        ConceptNode knowledge = node(3, ROOT_ID, ConceptNodeType.KNOWLEDGE, "语法", "/1/", 1, 10);
        knowledge.setContentMd("讲义");
        ConceptNode child = node(4, 2L, ConceptNodeType.KNOWLEDGE, "时态", "/1/2/", 2, 10);
        child.setContentMd("正文");

        when(nodeRepository.findAllByOrderByPathAscSortOrderAscIdAsc())
                .thenReturn(List.of(root, directory, knowledge, child));

        ConceptDtos.TreeResponse response = service.tree();
        ConceptDtos.ConceptNodeDto treeRoot = response.root();

        assertThat(treeRoot.nodeType()).isEqualTo(ConceptNodeType.ROOT);
        assertThat(treeRoot.children()).extracting(ConceptDtos.ConceptNodeDto::name)
                .containsExactly("语法", "英语");
        assertThat(treeRoot.children().get(0).hasContent()).isTrue();
        assertThat(treeRoot.children().get(1).hasContent()).isFalse();
        assertThat(treeRoot.children().get(1).children()).extracting(ConceptDtos.ConceptNodeDto::name)
                .containsExactly("时态");
    }
}
