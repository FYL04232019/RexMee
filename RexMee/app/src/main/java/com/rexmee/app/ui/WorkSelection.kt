package com.rexmee.app.ui

/** Editable identity decision. Zero is only the explicit skip sent to the
 * existing hierarchy planner. Null is pending and cannot leave this sheet. */
internal class WorkSelection(recommended: Int?) {
    var id: Int? = recommended
        private set
    var preselected = recommended != null
        private set
    val skipped get() = id == 0
    fun toggle(candidate: Int) = set(if (id == candidate) null else candidate)
    fun skip(checked: Boolean) = set(if (checked) 0 else null)
    fun set(value: Int?) {
        id = value
        preselected = false
    }
}

/** Ranking and title/year evidence belong to the candidate, not the decision. */
internal data class MatchEvidence(val score: Int, val exact: Boolean) {
    val label get() = "匹配评分：" + score + if (exact) " · 精确匹配" else ""
}
