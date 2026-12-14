package io.github.valeronm.breadcrumb.ui.map

/**
 * A frame still loading waits for the rest: a fit to part of it would move the camera twice. [framedWhole] is whether
 * the camera already shows a complete frame or a view of its own. The first complete frame glides rather than jumps,
 * since a jump lands where no tiles are drawn yet.
 */
internal fun refitsFrame(changed: Boolean, complete: Boolean, framedWhole: Boolean): Boolean = complete && (changed || !framedWhole)
