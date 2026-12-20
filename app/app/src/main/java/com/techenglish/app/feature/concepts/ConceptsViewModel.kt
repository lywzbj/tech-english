package com.techenglish.app.feature.concepts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techenglish.app.Graph
import com.techenglish.app.core.db.ConceptNodeEntity
import com.techenglish.app.core.markdown.TocEntry
import com.techenglish.app.core.markdown.extractToc
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 概念知识页状态：树 + 选中节点的讲义。 */
class ConceptsViewModel : ViewModel() {

    /** 树的一条可见行（展开态由 UI 维护）。 */
    data class TreeNode(
        val entity: ConceptNodeEntity,
        val expanded: Boolean,
        val hasChildren: Boolean,
    )

    data class StudyState(
        val node: ConceptNodeEntity? = null,
        val toc: List<TocEntry> = emptyList(),
        val focusAnchor: String? = null,
        /** 每次点目录自增，保证重复点同一标题也会再次滚动定位。 */
        val focusTick: Int = 0,
    )

    /** 全量节点（Room Flow）。 */
    val nodes: StateFlow<List<ConceptNodeEntity>> = Graph.db.syncDao().conceptNodes()
        .map { list -> list.filter { it.nodeType != "ROOT" } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _study = MutableStateFlow(StudyState())
    val study: StateFlow<StudyState> = _study

    fun openStudy(nodeId: Long) {
        viewModelScope.launch {
            val node = Graph.db.syncDao().conceptNode(nodeId) ?: return@launch
            val toc = node.contentMd?.let { extractToc(it) } ?: emptyList()
            _study.value = StudyState(node, toc)
        }
    }

    fun closeStudy() {
        _study.value = StudyState()
    }

    fun focusHeading(anchor: String) {
        val current = _study.value
        _study.value = current.copy(focusAnchor = anchor, focusTick = current.focusTick + 1)
    }
}
