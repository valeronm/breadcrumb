package io.github.valeronm.breadcrumb.ui.map

internal enum class FrameFit { NONE, JUMP, GLIDE }

/**
 * A frame still loading waits for the rest: a fit to part of it would move the camera twice. [framedWhole] is whether
 * the camera already shows a complete frame or a view of its own.
 */
internal fun frameFit(changed: Boolean, complete: Boolean, framedWhole: Boolean): FrameFit = when {
    !complete -> FrameFit.NONE
    !framedWhole -> FrameFit.JUMP
    changed -> FrameFit.GLIDE
    else -> FrameFit.NONE
}
