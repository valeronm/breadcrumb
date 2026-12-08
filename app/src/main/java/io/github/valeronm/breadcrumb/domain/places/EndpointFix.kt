package io.github.valeronm.breadcrumb.domain.places

import io.github.valeronm.breadcrumb.domain.Coordinate

/** An endpoint as a place's circle takes it in: where it lies, and whether it is the track's start or its end. */
data class EndpointFix(val at: Coordinate, val isStart: Boolean)
