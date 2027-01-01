package com.rexmee.app.ui

/** Editable identity decision. Null is an unconfirmed/unchecked card.
 * Only the explicit Next action converts unchecked works to planner skip scope. */
internal class WorkSelection(recommended: Int?) {
    var id: Int? = recommended
        private set
    var preselected = recommended != null
        private set
    fun toggle(candidate: Int) = set(if (id == candidate) null else candidate)
    fun set(value: Int?, suggested: Boolean = false) {
        id = value
        preselected = suggested
    }
}

/** Ranking and title/year evidence belong to the candidate, not the decision. */
internal data class MatchEvidence(val score: Int, val exact: Boolean) {
    val label get() = "匹配评分：" + score + if (exact) " · 精确匹配" else ""
}
