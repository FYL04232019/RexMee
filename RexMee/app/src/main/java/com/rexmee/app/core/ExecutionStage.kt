package com.rexmee.app.core

/** Object identity is independent of work already accounted for. */
internal data class ObjectPosition(val current: Int, val total: Int) {
    init { require(current in 1..total) }
}

internal data class ExecutionStage(
    val message: String,
    val position: ObjectPosition? = null,
    val completed: Int = 0,
    val denominator: Int? = null
) {
    // Only a verified terminal result can end the task. Keep the final milestone
    // for verification, even when the last request or byte has been sent.
    val permille: Int? get() = denominator?.takeIf { it > 0 }?.let {
        (completed.coerceAtLeast(0) * 1000L / it).coerceAtMost(990).toInt()
    }
}
