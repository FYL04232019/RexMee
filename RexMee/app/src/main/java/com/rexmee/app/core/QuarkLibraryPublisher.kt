package com.rexmee.app.core


/** Cross-feature lock to prevent simultaneous experimental and production Move. */
internal object QuarkMoveGate {
    val monitor = Any()
    @Volatile var epoch = 0L
        private set
    @Volatile var active = false
        set(value) {
            if (!value && field) epoch++
            field = value
        }
}

internal data class MoveReservationFailure(val message: String)

/** Reservation and release of the common drive mutation lock only. */
object QuarkLibraryPublisher {
    @Volatile private var moving = false

    internal fun reserveMove(expectedEpoch: Long,
                             authorizationIsCurrent: () -> Boolean,
                             checkPublication: () -> Unit): MoveReservationFailure? =
        synchronized(QuarkMoveGate.monitor) {
            if (moving || QuarkMoveGate.active || expectedEpoch != QuarkMoveGate.epoch)
                return@synchronized MoveReservationFailure("已有 Move 操作在进行或网盘状态已变化")
            try {
                checkPublication()
            } catch (_: Exception) {
                return@synchronized MoveReservationFailure("文件目前不处于普通状态，Move 已被业务层拒绝")
            }
            if (!authorizationIsCurrent())
                return@synchronized MoveReservationFailure("上架插件状态已变化，请重新预览并确认")
            moving = true
            QuarkMoveGate.active = true
            null
        }

    internal fun releaseMove() = synchronized(QuarkMoveGate.monitor) {
        moving = false
        QuarkMoveGate.active = false
    }

}
