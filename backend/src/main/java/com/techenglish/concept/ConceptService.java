package com.techenglish.concept;

import com.techenglish.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Global concept-knowledge tree. The tree is shared by all accounts, so methods
 * do not take a user id; authentication is enforced by the controller/security
 * layer. Every query loads live rows only via the entity's {@code @SQLRestriction}.
 *
 * <p>Tree rules:
 * <ul>
 *   <li>One ROOT row, path {@code /}, depth 0. It cannot be edited or deleted.</li>
 *   <li>DIRECTORY and KNOWLEDGE nodes may both contain children.</li>
 *   <li>Only KNOWLEDGE nodes own lecture material; a directory's content is null.</li>
 *   <li>Sibling names share one namespace and are compared case-insensitively.</li>
 *   <li>Deletion is leaf-only and physical, keeping the sibling unique index reusable.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class ConceptService {

    private static final int SORT_STEP = 10;
    private static final int MAX_PATH_LENGTH = 500;
    private static final int MAX_SUMMARY_LENGTH = 500;
    private static final int MAX_CONTENT_LENGTH = 20_000;

    private final ConceptNodeRepository nodeRepository;

    @Transactional(readOnly = true)
    public ConceptDtos.TreeResponse tree() {
        List<ConceptNode> nodes = nodeRepository.findAllByOrderByPathAscSortOrderAscIdAsc();
        ConceptNode root = nodes.stream()
                .filter(node -> node.getNodeType() == ConceptNodeType.ROOT)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Concept root node is missing"));

        Map<Long, List<ConceptNode>> childrenByParent = new HashMap<>();
        for (ConceptNode node : nodes) {
            if (node.getParentId() != null) {
                childrenByParent.computeIfAbsent(node.getParentId(), key -> new ArrayList<>()).add(node);
            }
        }
        childrenByParent.values().forEach(children -> children.sort(
                Comparator.comparingInt(ConceptNode::getSortOrder)
                        .thenComparingLong(ConceptNode::getId)));

        return new ConceptDtos.TreeResponse(toTreeDto(root, childrenByParent));
    }

    @Transactional(readOnly = true)
    public ConceptDtos.NodeDetail node(Long id) {
        return toDetail(requireNode(id));
    }

    @Transactional
    public ConceptDtos.NodeDetail createDirectory(ConceptDtos.DirectoryCreateRequest request) {
        ConceptNode parent = resolveParent(request.parentId());
        String name = normalizeName(request.name());
        requireNameAvailable(parent.getId(), name, null);
        ConceptNode node = newChild(parent, ConceptNodeType.DIRECTORY, name, null, null);
        return toDetail(nodeRepository.save(node));
    }

    @Transactional
    public ConceptDtos.NodeDetail createNode(ConceptDtos.NodeCreateRequest request) {
        ConceptNode parent = resolveParent(request.parentId());
        String name = normalizeName(request.name());
        requireNameAvailable(parent.getId(), name, null);
        ConceptNode node = newChild(parent, ConceptNodeType.KNOWLEDGE, name,
                normalizeSummary(request.summary()), requireContent(request.contentMd()));
        return toDetail(nodeRepository.save(node));
    }

    @Transactional
    public ConceptDtos.NodeDetail updateNode(Long id, ConceptDtos.NodeUpdateRequest request) {
        ConceptNode node = requireNode(id);
        if (node.getNodeType() == ConceptNodeType.ROOT) {
            throw ApiException.badRequest("CONCEPT_ROOT_PROTECTED", "根节点不能编辑或移动");
        }

        ConceptNode parent = resolveParent(request.parentId());
        boolean parentChanged = !Objects.equals(node.getParentId(), parent.getId());
        if (Objects.equals(parent.getId(), node.getId())
                || parent.getPath().startsWith(subtreePrefix(node))) {
            throw ApiException.badRequest("CONCEPT_CYCLE", "不能把节点移动到它自己或它的子节点下");
        }

        String name = normalizeName(request.name());
        requireNameAvailable(parent.getId(), name, node.getId());
        if (node.getNodeType() == ConceptNodeType.KNOWLEDGE) {
            node.setSummary(normalizeSummary(request.summary()));
            node.setContentMd(requireContent(request.contentMd()));
        } else {
            node.setSummary(null);
            node.setContentMd(null);
        }
        node.setName(name);

        if (parentChanged) {
            String oldSelfPrefix = subtreePrefix(node);
            String newPath = childPath(parent);
            int newDepth = parent.getDepth() + 1;
            requirePathLength(newPath);

            List<ConceptNode> descendants =
                    nodeRepository.findByPathStartingWithOrderByPathAsc(oldSelfPrefix);
            int depthDelta = newDepth - node.getDepth();
            for (ConceptNode descendant : descendants) {
                String suffix = descendant.getPath().substring(oldSelfPrefix.length());
                String descendantPath = newPath + node.getId() + "/" + suffix;
                requirePathLength(descendantPath);
                descendant.setPath(descendantPath);
                descendant.setDepth(descendant.getDepth() + depthDelta);
            }
            nodeRepository.saveAll(descendants);

            node.setParentId(parent.getId());
            node.setPath(newPath);
            node.setDepth(newDepth);
            node.setSortOrder(nextSortOrder(parent.getId()));
        }

        return toDetail(nodeRepository.save(node));
    }

    @Transactional
    public void deleteNode(Long id) {
        ConceptNode node = requireNode(id);
        if (node.getNodeType() == ConceptNodeType.ROOT) {
            throw ApiException.badRequest("CONCEPT_ROOT_PROTECTED", "根节点不能删除");
        }
        if (nodeRepository.countByParentId(id) > 0) {
            throw ApiException.conflict("CONCEPT_HAS_CHILDREN", "该节点下还有子节点，请先删除或移动子节点");
        }
        nodeRepository.delete(node);
    }

    private ConceptNode requireNode(Long id) {
        return nodeRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("CONCEPT_NODE_NOT_FOUND", "概念节点不存在"));
    }

    private ConceptNode resolveParent(Long parentId) {
        if (parentId == null) {
            return nodeRepository.findFirstByNodeType(ConceptNodeType.ROOT)
                    .orElseThrow(() -> new IllegalStateException("Concept root node is missing"));
        }
        return nodeRepository.findById(parentId)
                .orElseThrow(() -> ApiException.notFound("CONCEPT_PARENT_NOT_FOUND", "上级节点不存在"));
    }

    private ConceptNode newChild(ConceptNode parent, ConceptNodeType type, String name,
                                 String summary, String contentMd) {
        String path = childPath(parent);
        requirePathLength(path);
        ConceptNode node = new ConceptNode();
        node.setParentId(parent.getId());
        node.setNodeType(type);
        node.setName(name);
        node.setSummary(summary);
        node.setContentMd(contentMd);
        node.setPath(path);
        node.setDepth(parent.getDepth() + 1);
        node.setSortOrder(nextSortOrder(parent.getId()));
        return node;
    }

    /** Path of a child of {@code parent}: root "/" + id 1 -> "/1/". */
    private String childPath(ConceptNode parent) {
        return parent.getPath() + parent.getId() + "/";
    }

    /** Prefix shared by every descendant of {@code node}. */
    private String subtreePrefix(ConceptNode node) {
        return childPath(node);
    }

    private int nextSortOrder(Long parentId) {
        return nodeRepository.findFirstByParentIdOrderBySortOrderDescIdDesc(parentId)
                .map(node -> node.getSortOrder() + SORT_STEP)
                .orElse(SORT_STEP);
    }

    private String normalizeName(String name) {
        if (name == null) {
            throw ApiException.badRequest("CONCEPT_NAME_REQUIRED", "节点名称不能为空");
        }
        String normalized = Normalizer.normalize(
                name.strip().replaceAll("[\\s\\p{Z}]+", " "), Normalizer.Form.NFC);
        if (normalized.isBlank()) {
            throw ApiException.badRequest("CONCEPT_NAME_REQUIRED", "节点名称不能为空");
        }
        if (normalized.length() > 120) {
            throw ApiException.badRequest("CONCEPT_NAME_TOO_LONG", "节点名称不能超过 120 个字符");
        }
        return normalized;
    }

    private void requireNameAvailable(Long parentId, String name, Long excludeId) {
        boolean exists = excludeId == null
                ? nodeRepository.existsByParentIdAndNameIgnoreCase(parentId, name)
                : nodeRepository.existsByParentIdAndNameIgnoreCaseAndIdNot(parentId, name, excludeId);
        if (exists) {
            throw ApiException.conflict("CONCEPT_NAME_TAKEN", "同一层级下已存在同名目录或节点");
        }
    }

    private String requireContent(String contentMd) {
        if (contentMd == null || contentMd.isBlank()) {
            throw ApiException.badRequest("CONCEPT_CONTENT_REQUIRED", "知识节点必须填写讲义内容");
        }
        if (contentMd.length() > MAX_CONTENT_LENGTH) {
            throw ApiException.badRequest("CONCEPT_CONTENT_TOO_LONG", "讲义不能超过 20000 个字符");
        }
        return contentMd;
    }

    /** Summaries are optional; blank input clears the field. Line breaks are kept. */
    private String normalizeSummary(String summary) {
        if (summary == null) {
            return null;
        }
        String normalized = Normalizer.normalize(summary.strip(), Normalizer.Form.NFC);
        if (normalized.isEmpty()) {
            return null;
        }
        if (normalized.length() > MAX_SUMMARY_LENGTH) {
            throw ApiException.badRequest("CONCEPT_SUMMARY_TOO_LONG", "摘要不能超过 500 个字符");
        }
        return normalized;
    }

    private void requirePathLength(String path) {
        if (path.length() > MAX_PATH_LENGTH) {
            throw ApiException.badRequest("CONCEPT_TREE_TOO_DEEP", "目录层级过深");
        }
    }

    private ConceptDtos.ConceptNodeDto toTreeDto(ConceptNode node,
                                                 Map<Long, List<ConceptNode>> childrenByParent) {
        List<ConceptDtos.ConceptNodeDto> children =
                childrenByParent.getOrDefault(node.getId(), List.of()).stream()
                        .map(child -> toTreeDto(child, childrenByParent))
                        .toList();
        return new ConceptDtos.ConceptNodeDto(
                node.getId(),
                node.getParentId(),
                node.getNodeType(),
                node.getName(),
                node.getSortOrder(),
                node.getDepth(),
                node.getContentMd() != null && !node.getContentMd().isBlank(),
                children);
    }

    private ConceptDtos.NodeDetail toDetail(ConceptNode node) {
        return new ConceptDtos.NodeDetail(
                node.getId(),
                node.getParentId(),
                node.getNodeType(),
                node.getName(),
                node.getSummary(),
                node.getContentMd(),
                node.getDepth(),
                node.getUpdatedAt());
    }
}
