package com.techenglish.vector;

/** 文章被软删后发布，AFTER_COMMIT 清理其全部向量分块（见 VectorSearchService）。 */
public record ArticleDeletedEvent(Long articleId) {
}
