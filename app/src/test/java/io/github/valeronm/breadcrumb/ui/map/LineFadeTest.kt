package io.github.valeronm.breadcrumb.ui.map

import com.google.gson.JsonParser
import io.github.valeronm.breadcrumb.domain.Coordinate
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class LineFadeTest {

    @Test fun `a faded color keeps its share of the ink over the ground`() {
        assertEquals(0xFF40_40_40.toInt(), mutedArgb(0xFFFFFFFF.toInt(), groundArgb = 0xFF000000.toInt(), keep = 0.25f))
    }

    @Test fun `a faded line draws every pen, border and band too, in its faded color`() {
        val line = CasedLine(listOf(Coordinate(0.0, 0.0), Coordinate(0.001, 0.0), Coordinate(0.002, 0.0)), intArrayOf(RED), BooleanArray(3), false, false)
        val ground = landArgb(dark = true)
        val keep = mutedKeep(dark = true)

        val plain = casedStrokes(listOf(line), zoom = 16)
        val faded = casedStrokes(listOf(line.muted(keep, ground)), zoom = 16)

        assertEquals(plain.map { it.pen to mutedArgb(it.argb, ground, keep) }, faded.map { it.pen to it.argb })
    }

    @Test fun `the ground muted lines fade toward is the land each bundled style draws`() {
        assertEquals(earthArgb("protomaps-light.json"), landArgb(dark = false))
        assertEquals(earthArgb("protomaps-dark.json"), landArgb(dark = true))
    }

    private fun earthArgb(style: String): Int {
        val layers = JsonParser.parseString(File("src/main/assets/$style").readText()).asJsonObject.getAsJsonArray("layers")
        val earth = layers.map { it.asJsonObject }.single { it.get("id").asString == "earth" }
        val hex = earth.getAsJsonObject("paint").get("fill-color").asString
        return (0xFF000000 or hex.removePrefix("#").toLong(16)).toInt()
    }

    private companion object {
        const val RED = 0xFFFF0000.toInt()
    }
}
