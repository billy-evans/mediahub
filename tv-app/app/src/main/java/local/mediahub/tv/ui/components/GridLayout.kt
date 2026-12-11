package local.mediahub.tv.ui.components

/**
 * The row that sits at the top of the viewport after moving to [targetRow].
 *
 * The selected row is pinned to the top, always, whichever way the remote
 * moved. It used to be pinned only when moving up: moving down put the entered
 * row at the *bottom* so the row being left stayed visible above it. That is
 * fine only while two full rows fit. Search's grid is shorter than that, so its
 * selected row was pushed below the bottom edge and its title and details were
 * cut off — the one row that must never be cut. Pinning it means the selected
 * title is always whole, and the row below is what peeks.
 *
 * Pure function: unit-tested in `GridNavigationTest`.
 */
fun anchorRowFor(targetRow: Int): Int = targetRow.coerceAtLeast(0)
