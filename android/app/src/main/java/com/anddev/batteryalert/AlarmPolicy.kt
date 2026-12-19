package com.anddev.batteryalert

internal fun chargeTarget(level: Int): Int = ((level.coerceIn(60, 100) + 2) / 5) * 5

internal enum class ChargeAction { RESET, RING, QUIET, WAIT }

internal fun chargeAction(
    enabled: Boolean, plugged: Boolean, level: Int, target: Int,
    notified: Boolean, ringing: Boolean, quiet: Boolean,
): ChargeAction = when {
    !enabled || !plugged -> ChargeAction.RESET
    notified && !ringing -> ChargeAction.WAIT
    level < target -> ChargeAction.WAIT
    quiet -> ChargeAction.QUIET
    else -> ChargeAction.RING
}
