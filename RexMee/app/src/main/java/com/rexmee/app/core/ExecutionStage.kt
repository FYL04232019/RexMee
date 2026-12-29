package com.rexmee.app.core

/** Object identity is independent of work already accounted for. */
internal data class ObjectPosition(val current: Int, val total: Int) {
    init { require(current in 1..total) }
}

internal data class OperationStep(val current: Int, val total: Int, val path: String?) {
    init { require(current in 1..total) }
}

/** Identity ordering is stable across movie versions and TV seasons/episodes. */
internal fun <T> workPositions(keys: List<T>): List<ObjectPosition> {
    val works = keys.distinct().withIndex().associate { it.value to it.index+1 }
    return keys.map { ObjectPosition(works.getValue(it),works.size) }
}

internal data class ExecutionStage(
    val message: String,
    val position: ObjectPosition? = null,
    val completed: Int = 0,
    val denominator: Int? = null,
    val step: OperationStep? = null
) {
    val summary: String get() = step?.let {
        val detail = "${it.current}/${it.total}" + it.path?.let { path -> " · $path" }.orEmpty()
        "$message\n$detail"
    } ?: message

    // Only a verified terminal result can end the task. Keep the final milestone
    // for verification, even when the last request or byte has been sent.
    val permille: Int? get() = denominator?.takeIf { it > 0 }?.let {
        (completed.coerceAtLeast(0) * 1000L / it).coerceAtMost(990).toInt()
    }
}
