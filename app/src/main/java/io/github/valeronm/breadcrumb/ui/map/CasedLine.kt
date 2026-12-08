package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.data.JourneyLine
import io.github.valeronm.breadcrumb.data.db.TrackPoint
import io.github.valeronm.breadcrumb.domain.Coordinate
import io.github.valeronm.breadcrumb.domain.tracks.PathSmoother
import kotlin.math.IEEErem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * A line drawn with a casing: its fixes; for the leg arriving at each, its color and whether nobody watched it; and
 * whether its writer implied the motion. A line in one color is given that color alone rather than one per fix. A muted
 * line says how much of its color it keeps over the land ([keep]), once for the whole line or for each leg, and the
 * land's color it is blended toward ([inked]). It is drawn in [runs] ([lineRuns]), inclusive ranges of its fixes.
 */
internal class CasedLine private constructor(
    /**
     * Where the line passes each fix, longitude and latitude interleaved ([lonLatOf], [PathSmoother]); never written,
     * since whoever built the line may hold it too.
     */
    val lonLat: DoubleArray,
    private val ink: LineInk,
    val unwatched: BooleanArray,
    val unmeasured: Boolean,
    val greatCircleLegs: Boolean,
    /** The fixes on the map's plane ([worldOf]), x and y interleaved. */
    private val world: DoubleArray,
) {
    constructor(
        lonLat: DoubleArray,
        colors: IntArray,
        unwatched: BooleanArray,
        unmeasured: Boolean,
        greatCircleLegs: Boolean,
    ) : this(lonLat, LineInk(colors), unwatched, unmeasured, greatCircleLegs, worldOf(lonLat))

    constructor(
        positions: List<Coordinate>,
        colors: IntArray,
        unwatched: BooleanArray,
        unmeasured: Boolean,
        greatCircleLegs: Boolean,
    ) : this(lonLatOf(positions), colors, unwatched, unmeasured, greatCircleLegs)

    constructor(
        points: List<TrackPoint>,
        lonLat: DoubleArray,
        colors: IntArray,
        unmeasured: Boolean,
        greatCircleLegs: Boolean = false,
    ) : this(lonLat, colors, BooleanArray(points.size) { points[it].segmentStart }, unmeasured, greatCircleLegs)

    /** [line] in [argb], a run per watched stretch. */
    constructor(line: JourneyLine, argb: Int) : this(line, LineInk(intArrayOf(argb)))

    /**
     * [line] in [colors], one or one per fix, a run per watched stretch, each leg keeping its share of [keeps], one or
     * one per fix, over [groundArgb].
     */
    constructor(line: JourneyLine, colors: IntArray, keeps: FloatArray, groundArgb: Int) :
        this(line, LineInk(colors, LineInk.Muting(keeps, groundArgb)))

    private constructor(line: JourneyLine, ink: LineInk) : this(
        line.lonLat,
        ink,
        BooleanArray(line.fixCount).also { unwatched -> for (fixes in line.stretchFixes) unwatched[fixes.first] = true },
        line.unmeasured,
        line.greatCircle,
        worldOf(line.lonLat),
    )

    init {
        require(ink.fits(lonLat.size / 2))
    }

    val positions: List<Coordinate> = coordinatesOf(lonLat)

    val runs: List<IntRange> = lineRuns(this)

    /** The color of the leg arriving at [fix]. */
    fun color(fix: Int): Int = ink.color(fix)

    /** How much of its color the leg arriving at [fix] keeps over the land: 1 unless the line is muted. */
    fun keep(fix: Int): Float = ink.keep(fix)

    /** A pen's [argb] as the leg arriving at [fix] draws it: blended toward the land by what it keeps there ([keep]). */
    fun inked(argb: Int, fix: Int): Int = ink.inked(argb, fix)

    fun muted(keep: Float, groundArgb: Int): CasedLine =
        CasedLine(lonLat, ink.muted(LineInk.Muting(floatArrayOf(keep), groundArgb)), unwatched, unmeasured, greatCircleLegs, world)

    fun x(fix: Int): Double = world[2 * fix]

    fun y(fix: Int): Double = world[2 * fix + 1]

    /** The square of how far apart fixes [a] and [b] lie on the map's plane. */
    fun squaredSpan(a: Int, b: Int): Double = squaredLength(x(b) - x(a), y(b) - y(a))

    fun without(cut: BooleanArray): CasedLine {
        val keptCount = cut.count { !it }
        if (keptCount == positions.size) return this
        val kept = IntArray(keptCount)
        var next = 0
        for (fix in cut.indices) if (!cut[fix]) kept[next++] = fix
        return CasedLine(
            DoubleArray(kept.size * 2) { lonLat[2 * kept[it / 2] + it % 2] },
            ink.at(kept),
            BooleanArray(kept.size) { unwatched[kept[it]] },
            unmeasured,
            greatCircleLegs,
            DoubleArray(kept.size * 2) { world[2 * kept[it / 2] + it % 2] },
        )
    }
}

/**
 * How a line's legs are inked: each one's color, one for the whole line or one per fix, and the [Muting] of a muted
 * line.
 */
private class LineInk(private val colors: IntArray, private val muting: Muting? = null) {
    /** How much of its color each leg keeps, one for the whole line or one per fix, blended toward [groundArgb]. */
    class Muting(val keeps: FloatArray, val groundArgb: Int)

    fun fits(fixCount: Int): Boolean = colors.size.wholeOrPerFix(fixCount) && (muting == null || muting.keeps.size.wholeOrPerFix(fixCount))

    fun color(fix: Int): Int = colors[if (colors.size == 1) 0 else fix]

    fun keep(fix: Int): Float = muting?.keeps?.let { it[if (it.size == 1) 0 else fix] } ?: 1f

    fun inked(argb: Int, fix: Int): Int {
        val muting = muting ?: return argb
        val keep = keep(fix)
        return if (keep < 1f) mutedArgb(argb, muting.groundArgb, keep) else argb
    }

    fun muted(muting: Muting): LineInk = LineInk(colors, muting)

    /** The ink of the [kept] fixes alone. */
    fun at(kept: IntArray): LineInk = LineInk(
        colors.at(kept),
        muting?.let { m -> Muting(if (m.keeps.size == 1) m.keeps else FloatArray(kept.size) { k -> m.keeps[kept[k]] }, m.groundArgb) },
    )

    private fun IntArray.at(kept: IntArray): IntArray = if (size == 1) this else IntArray(kept.size) { this[kept[it]] }

    private fun Int.wholeOrPerFix(fixCount: Int) = this == 1 || this == fixCount
}

/**
 * [lonLat]'s fixes on the Web Mercator plane the map draws, [WORLD_DP] wide: a distance there is the distance on screen
 * at zoom 0, at every latitude.
 */
private fun worldOf(lonLat: DoubleArray): DoubleArray {
    val world = DoubleArray(lonLat.size)
    for (i in lonLat.indices step 2) {
        world[i] = worldX(lonLat[i])
        world[i + 1] = worldY(lonLat[i + 1])
    }
    return world
}

internal fun worldX(lonDeg: Double): Double = (lonDeg + HALF_TURN_DEG) / FULL_TURN_DEG * WORLD_DP

/** Grows northward, unlike a screen's y. */
internal fun worldY(latDeg: Double): Double = ln(tan(PI / 4 + Math.toRadians(latDeg) / 2)) / (2 * PI) * WORLD_DP

/**
 * Where the drawn line starts and stops, as inclusive index ranges into its fixes. A color change
 * shares its boundary fix between the run that ends on it and the one that starts from it, so the
 * line stays unbroken. A segment break does not: [unwatched] marks a fix whose arriving leg nobody
 * watched ([TrackPoint.segmentStart]), so the run ends before it, the next starts on it, and the leg
 * across is never drawn. A run needs two fixes to be a line, so a lone fix between two cuts draws
 * nothing.
 */
private fun lineRuns(line: CasedLine): List<IntRange> {
    val count = line.unwatched.size
    val runs = ArrayList<IntRange>()
    fun add(first: Int, untilExclusive: Int) {
        if (untilExclusive - first >= 2) runs.add(first..untilExclusive - 1)
    }
    var from = 0
    // A fix's color is its arriving leg's (TrackColoring.colors), so a run's color is the one at its
    // last index.
    for (arrival in 1 until count) {
        if (line.unwatched[arrival]) {
            add(from, arrival)
            from = arrival
        } else if (arrival >= 2 && (line.color(arrival) != line.color(arrival - 1) || line.keep(arrival) != line.keep(arrival - 1))) {
            add(from, arrival)
            from = arrival - 1
        }
    }
    add(from, count)
    return runs
}

/** Widest first: each pen covers the one before it but for a rim on either side. */
internal enum class Pen(val widthDp: Float) {
    CASING_BORDER(6.5f),
    CASING_BAND(5f),
    COLOR(TRACK_LINE_WIDTH),
}

/** A pen drawn along [fixes] of line [line], the [stretch]th of the stretches [casedStrokes] cut. */
internal class Stroke(val line: Int, val stretch: Int, val fixes: IntRange, val pen: Pen, val argb: Int, val dashed: Boolean)

/**
 * Every stroke [lines] are drawn with, in drawing order: line by line and stretch by stretch, so where a track
 * crosses itself, or a later part crosses an earlier one, the later pass covers the earlier one casing and all.
 *
 * Stretches are ordered in pieces, each reaching at least the casing's width at [zoom] from where it starts: anything
 * narrower draws as a ring across the line rather than as one pass over another. A stop's flicker of colors is one
 * piece. [zoom] is the lowest the strokes are drawn at. A turn is read only between fixes the casing's width apart at
 * the next band's zoom ([CASED_ZOOMS]), the closest the strokes are drawn at.
 *
 * A piece's band is drawn after the next piece's border, and its color after the next piece's band, so where two
 * pieces meet a color change shows no ring of casing across the line. No order also lets a piece fully cover the one
 * two before it: its border is drawn under that piece's color. Where the line turns back on itself ([FOLD_TURN]), two
 * stretches overlap beyond their meeting fix, and the later one starts a piece drawn after every stroke before it.
 *
 * A dash is set per layer, so a dashed line's casing is drawn solid and in order, and only its color is dashed. A muted
 * stretch has every pen blended toward the land by what its line keeps there ([CasedLine.inked]).
 */
internal fun casedStrokes(lines: List<CasedLine>, zoom: Int): List<Stroke> {
    val casing = casing(zoom)
    val shortestLeg = casing(CASED_ZOOMS.firstOrNull { it > zoom } ?: zoom)
    val stretches = lines.flatMapIndexed { index, line -> line.runs.flatMap { run -> stretchesOf(index, line, run, shortestLeg) } }
    val pens = Pen.entries
    val strokes = ArrayList<Stroke>(stretches.size * pens.size)
    // Each stroke's drawing key above its index, so a sort keeps the strokes of one key in the order they were made.
    val order = LongArray(stretches.size * pens.size)
    var step = 0
    // Where the open piece starts on the map's plane; NaN while none is open.
    var pieceX = Double.NaN
    var pieceY = Double.NaN
    stretches.forEachIndexed { k, stretch ->
        val line = lines[stretch.line]
        val folds = k > 0 && turn(stretches[k - 1].exit, stretch.entry) >= FOLD_TURN
        if (folds) {
            step += pens.size
        } else if (k > 0 && pieceX.isNaN()) {
            step++
        }
        if (folds || pieceX.isNaN()) {
            pieceX = line.x(stretch.fixes.first)
            pieceY = line.y(stretch.fixes.first)
        }
        if (line.reaches(stretch.fixes, pieceX, pieceY, casing)) {
            pieceX = Double.NaN
            pieceY = Double.NaN
        }
        // A stretch's casing is as see-through as its color, and one faded to nothing is not drawn.
        val color = line.color(stretch.fixes.last)
        val alpha = color and ALPHA_MASK
        if (alpha == 0) return@forEachIndexed
        for (pen in pens) {
            val argb = when (pen) {
                Pen.CASING_BORDER -> CASING_BORDER_ARGB and ALPHA_MASK.inv() or alpha
                Pen.CASING_BAND -> CASING_BAND_ARGB and ALPHA_MASK.inv() or alpha
                Pen.COLOR -> color
            }.let { line.inked(it, stretch.fixes.last) }
            order[strokes.size] = (pens.size * (step + pen.ordinal) + pen.ordinal).toLong() shl Int.SIZE_BITS or strokes.size.toLong()
            strokes += Stroke(stretch.line, k, stretch.fixes, pen, argb, dashed = pen == Pen.COLOR && line.unmeasured)
        }
    }
    order.sort(0, strokes.size)
    return List(strokes.size) { strokes[order[it].toInt()] }
}

private fun CasedLine.reaches(fixes: IntRange, fromX: Double, fromY: Double, distance: Double): Boolean {
    for (i in fixes) {
        if (squaredLength(x(i) - fromX, y(i) - fromY) >= distance * distance) return true
    }
    return false
}

/**
 * [line] as a zoom band draws it at [zoom] and closer: each run kept to both its ends and the fixes it needs to stay
 * within [BAND_TOLERANCE] casing widths of its path ([keepSimplified]).
 */
internal fun bandLine(line: CasedLine, zoom: Int): CasedLine {
    val tolerance = casing(zoom) * BAND_TOLERANCE
    val cut = BooleanArray(line.positions.size) { true }
    for (run in line.runs) keepSimplified(line, run, tolerance, cut)
    return line.without(cut)
}

/**
 * Clears in [cut] both ends of [fixes] and, by Douglas–Peucker, each fix between two kept ones lying further than
 * [tolerance] from the leg joining them.
 */
private fun keepSimplified(line: CasedLine, fixes: IntRange, tolerance: Double, cut: BooleanArray) {
    cut[fixes.first] = false
    cut[fixes.last] = false
    // A stack rather than recursion: a run can hold tens of thousands of fixes.
    var pending = intArrayOf(fixes.first, fixes.last)
    var size = pending.size
    while (size > 0) {
        val b = pending[--size]
        val a = pending[--size]
        val ax = line.x(a)
        val ay = line.y(a)
        val dx = line.x(b) - ax
        val dy = line.y(b) - ay
        val length = squaredLength(dx, dy)
        val inverse = if (length == 0.0) 0.0 else 1 / length
        var farthest = -1
        var farthestSquared = tolerance * tolerance
        for (i in a + 1 until b) {
            val px = line.x(i) - ax
            val py = line.y(i) - ay
            val along = ((px * dx + py * dy) * inverse).coerceIn(0.0, 1.0)
            val squared = squaredLength(along * dx - px, along * dy - py)
            if (squared > farthestSquared) {
                farthest = i
                farthestSquared = squared
            }
        }
        if (farthest < 0) continue
        cut[farthest] = false
        if (size + 4 > pending.size) pending = pending.copyOf(pending.size * 2)
        pending[size++] = a
        pending[size++] = farthest
        pending[size++] = farthest
        pending[size++] = b
    }
}

/** Fixes of one line drawn as a unit, with the headings of its first and last legs: NaN where every leg has no length. */
private class Stretch(val line: Int, val fixes: IntRange, val entry: Double, val exit: Double)

/**
 * [run] cut wherever it has turned a quarter circle, the stretches either side sharing the fix. A stretch turning
 * less than a half circle cannot cross itself, and one held under a quarter cannot cross its neighbor but across a
 * sharp corner. A heading is read between fixes at least [shortestLeg] apart.
 */
private fun stretchesOf(index: Int, line: CasedLine, run: IntRange, shortestLeg: Double): List<Stretch> {
    val stretches = ArrayList<Stretch>(1)
    var start = run.first
    var anchor = run.first
    var entry = Double.NaN
    var heading = Double.NaN
    var turned = 0.0
    for (i in run.first + 1..run.last) {
        if (line.squaredSpan(anchor, i) < shortestLeg * shortestLeg) continue
        val next = atan2(line.y(i) - line.y(anchor), line.x(i) - line.x(anchor))
        if (heading.isNaN()) {
            entry = next
        } else {
            turned += turn(heading, next)
            if (turned >= PI / 2) {
                stretches += Stretch(index, start..anchor, entry, heading)
                start = anchor
                entry = next
                turned = 0.0
            }
        }
        heading = next
        anchor = i
    }
    stretches += Stretch(index, start..run.last, entry, heading)
    return stretches
}

private fun turn(from: Double, to: Double): Double = abs((to - from).IEEErem(2 * PI))

private fun squaredLength(dx: Double, dy: Double): Double = dx * dx + dy * dy

/** The casing's width at [zoom] on the map's plane ([worldOf]). */
private fun casing(zoom: Int): Double = Pen.CASING_BORDER.widthDp / 2.0.pow(zoom)

/** A turn past which two stretches meeting at a fix lie over each other for more than their caps. */
private const val FOLD_TURN = 2 * PI / 3
internal const val WORLD_DP = 512.0
private const val HALF_TURN_DEG = 180.0
private const val FULL_TURN_DEG = 360.0

/** How far a zoom band's line may stray from its path, as a share of the casing's width at the band's lowest zoom. */
private const val BAND_TOLERANCE = 0.0625

private const val CASING_BORDER_ARGB = 0xFF000000.toInt()
private const val CASING_BAND_ARGB = 0xFFFFFFFF.toInt()

/**
 * Blended toward [groundArgb] rather than made translucent, so no pen shows through the one drawn over it.
 */
internal fun mutedArgb(argb: Int, groundArgb: Int, keep: Float): Int {
    fun channel(shift: Int) = ((argb ushr shift and 0xFF) * keep + (groundArgb ushr shift and 0xFF) * (1 - keep)).roundToInt() shl shift
    return (argb and ALPHA_MASK) or channel(16) or channel(8) or channel(0)
}

internal fun landArgb(dark: Boolean): Int = if (dark) DARK_EARTH_ARGB else LIGHT_EARTH_ARGB

internal fun mutedKeep(dark: Boolean): Float = contextOpacity(dark, DARK_MUTED_KEEP)

private const val ALPHA_MASK = 0xFF000000.toInt()

// The `earth` fill of assets/protomaps-{light,dark}.json, which a refresh of those styles may change.
private const val LIGHT_EARTH_ARGB = 0xFFE2DFDA.toInt()
private const val DARK_EARTH_ARGB = 0xFF1F1F1F.toInt()

private const val DARK_MUTED_KEEP = 0.4f
