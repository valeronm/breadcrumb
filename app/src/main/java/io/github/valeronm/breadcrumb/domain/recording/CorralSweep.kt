package io.github.valeronm.breadcrumb.domain.recording

import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.DistanceFn

/**
 * A corral is a maximal run of fixes within [Params.corralRadiusM] of their own running mean for at
 * least [Params.minStayMs]. A fix beyond [Params.exitHardRadiusM] ends it immediately, one merely
 * outside it only after [Params.exitConfirmMs] without re-entry, so wandering at the edge doesn't
 * split one stop. The span is wall-clock between samples: a stitched track's gap is credited when
 * the next stretch resumes inside, and ends the corral at the last fix inside when it resumes
 * elsewhere.
 */
object CorralSweep {

    data class Params(
        val corralRadiusM: Double,
        val minStayMs: Long,
        /** Lets a fix poke past the edge and return without ending the corral. */
        val exitConfirmMs: Long,
        val exitHardRadiusM: Double,
        val mergeGapMs: Long,
        val mergeDistM: Double,
        /** Net entry-to-exit progress above this rate is a slow transit, not a stay. */
        val maxDriftMPerMin: Double,
        /** At most one sample per this interval; bounds the sweep's cost and its boundary resolution. */
        val decimateMs: Long,
    )

    /** [entryTs]..[exitTs] are real fix timestamps bounding the in-corral run. */
    data class Corral(
        val entryTs: Long,
        val exitTs: Long,
        val centroid: Coordinate,
        /** Decimated samples inside the corral. */
        val sampleCount: Int,
    )

    fun detect(
        points: List<TrackPoint>,
        params: Params,
        distance: DistanceFn,
    ): List<Corral> {
        val samples = decimate(points.filter { !it.ignored }, params.decimateMs)
        if (samples.size < 2) return emptyList()
        if (samples.last().timestamp - samples.first().timestamp < params.minStayMs) return emptyList()
        return merge(sweep(samples, params, distance), params, distance)
    }

    /** The last point always survives, so a corral that runs to the end of the track exits at the real final fix. */
    private fun decimate(points: List<TrackPoint>, intervalMs: Long): List<TrackPoint> {
        if (points.size < 2) return points
        val out = ArrayList<TrackPoint>()
        var lastKept: Long? = null
        for (p in points) {
            if (lastKept == null || p.timestamp - lastKept >= intervalMs) {
                out.add(p)
                lastKept = p.timestamp
            }
        }
        if (out.last() !== points.last()) out.add(points.last())
        return out
    }

    private fun sweep(pts: List<TrackPoint>, params: Params, distance: DistanceFn): List<Corral> {
        val out = ArrayList<Corral>()
        var i = 0
        while (i < pts.size - 1) {
            var cLat = pts[i].latitude
            var cLon = pts[i].longitude
            var members = 1
            var lastInside = i
            var j = i + 1
            while (j < pts.size) {
                val p = pts[j]
                val d = distance.meters(p.latitude, p.longitude, cLat, cLon)
                when {
                    d <= params.corralRadiusM -> {
                        cLat += (p.latitude - cLat) / (members + 1)
                        cLon += (p.longitude - cLon) / (members + 1)
                        members++
                        lastInside = j
                    }

                    d > params.exitHardRadiusM -> break

                    p.timestamp - pts[lastInside].timestamp >= params.exitConfirmMs -> break
                }
                j++
            }
            val span = pts[lastInside].timestamp - pts[i].timestamp
            // A slow curved walk can hold the corral past minStayMs while passing through it.
            val netM = distance.meters(
                pts[i].latitude, pts[i].longitude,
                pts[lastInside].latitude, pts[lastInside].longitude,
            )
            val transit = span > 0 && netM / (span / 60_000.0) > params.maxDriftMPerMin
            if (span >= params.minStayMs && !transit) {
                out.add(Corral(pts[i].timestamp, pts[lastInside].timestamp, Coordinate(cLat, cLon), members))
                i = lastInside + 1
            } else {
                // Advancing one sample, not to the break point: approach points seeded into the
                // centroid can drag it off the true stop and mask it.
                i++
            }
        }
        return out
    }

    private fun merge(corrals: List<Corral>, params: Params, distance: DistanceFn): List<Corral> {
        if (corrals.size < 2) return corrals
        val out = ArrayList<Corral>()
        var cur = corrals.first()
        for (next in corrals.drop(1)) {
            val closeInTime = next.entryTs - cur.exitTs <= params.mergeGapMs
            val closeInSpace = distance.meters(
                cur.centroid.lat, cur.centroid.lon, next.centroid.lat, next.centroid.lon,
            ) <= params.mergeDistM
            cur = if (closeInTime && closeInSpace) {
                val total = cur.sampleCount + next.sampleCount
                Corral(
                    entryTs = cur.entryTs,
                    exitTs = next.exitTs,
                    centroid = Coordinate(
                        (cur.centroid.lat * cur.sampleCount + next.centroid.lat * next.sampleCount) / total,
                        (cur.centroid.lon * cur.sampleCount + next.centroid.lon * next.sampleCount) / total,
                    ),
                    sampleCount = total,
                )
            } else {
                out.add(cur)
                next
            }
        }
        out.add(cur)
        return out
    }
}
