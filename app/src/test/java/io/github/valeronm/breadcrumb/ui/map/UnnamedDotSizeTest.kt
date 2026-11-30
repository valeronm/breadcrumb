package io.github.valeronm.breadcrumb.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.hypot

/** Reads `src/main/res` directly, which `app/build.gradle.kts` declares as an input to the test task. */
class UnnamedDotSizeTest {

    @Test
    fun `every unnamed dot's halo reaches as far as the room it claims`() {
        val drawables = File("src/main/res/drawable").listFiles { f -> f.name.startsWith("ic_marker_unnamed") }.orEmpty()
        assertTrue("no unnamed dot drawables found", drawables.isNotEmpty())
        for (file in drawables) {
            assertEquals(file.name, DOT_RADIUS_DP, haloRadiusDp(file), 0.01f)
        }
    }

    private fun haloRadiusDp(file: File): Float {
        val vector = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val widthDp = vector.getAttribute("android:width").removeSuffix("dp").toFloat()
        val viewport = vector.getAttribute("android:viewportWidth").toFloat()
        val paths = vector.getElementsByTagName("path")
        val halo = (0 until paths.length).map { paths.item(it) as Element }
            .single { it.getAttribute("android:fillColor") == "#FFFFFF" }
        // The halo is a polygon stroked with round joins, so it reaches its farthest corner plus half the stroke.
        val center = viewport / 2
        val corners = Regex("""[ML]([\d.]+),([\d.]+)""").findAll(halo.getAttribute("android:pathData"))
            .map { hypot(it.groupValues[1].toFloat() - center, it.groupValues[2].toFloat() - center) }
            .toList()
        assertTrue("${file.name}: no absolute corners in the halo", corners.isNotEmpty())
        val stroke = halo.getAttribute("android:strokeWidth").ifEmpty { "0" }.toFloat()
        if (stroke > 0f) assertEquals("${file.name}: reach assumes round joins", "round", halo.getAttribute("android:strokeLineJoin"))
        return widthDp * (corners.max() + stroke / 2) / viewport
    }
}
