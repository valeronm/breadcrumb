package io.github.valeronm.breadcrumb.ui.map

import io.github.valeronm.breadcrumb.domain.Coordinate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverviewCollectionTest {

    private fun place(key: String, visits: Int, label: String? = key) =
        OverviewPlace(PlaceMarker(Coordinate(0.0, 0.00001 * visits), label), key = key, visits = visits)

    private fun reveals(places: List<OverviewPlace>, highlightKey: String? = null): Map<String, Reveal> =
        overviewCollection(places, highlightKey).features()!!.associate {
            it.getStringProperty("key") to
                Reveal(it.getNumberProperty("dotZoom").toInt(), it.getNumberProperty("pinZoom")?.toInt())
        }

    @Test
    fun `the more visited of two named places takes its pin first`() {
        val shown = reveals(listOf(place("rare", visits = 1), place("daily", visits = 40)))

        assertEquals(0, shown.getValue("daily").pinZoom)
        assertTrue(shown.getValue("rare").pinZoom!! > 0)
    }

    @Test
    fun `a named place takes room before an unnamed one however often that was visited`() {
        val shown = reveals(listOf(place("cluster", visits = 40, label = null), place("cafe", visits = 1)))

        assertEquals(0, shown.getValue("cafe").pinZoom)
        assertEquals(null, shown.getValue("cluster").pinZoom)
        assertTrue(shown.getValue("cluster").dotZoom > 0)
    }

    @Test
    fun `the highlighted place takes its pin first, named or not`() {
        val shown = reveals(
            listOf(place("daily", visits = 40), place("spot", visits = 1, label = null)),
            highlightKey = "spot",
        )

        assertEquals(0, shown.getValue("spot").pinZoom)
        assertTrue(shown.getValue("daily").dotZoom > 0)
    }

    @Test
    fun `the highlighted place keeps its pin over a busier one, and the rest are muted`() {
        val places = listOf(place("daily", visits = 40), place("cafe", visits = 40, label = null))
        val features = overviewCollection(places, "cafe").features()!!.associateBy { it.getStringProperty("key") }

        assertEquals(0, features.getValue("cafe").getNumberProperty("pinZoom"))
        assertEquals(true, features.getValue("daily").getBooleanProperty("muted"))
        assertEquals(false, features.getValue("cafe").hasProperty("muted"))
    }

    @Test
    fun `places outside the unmuted ones are muted, and an unmuted one draws as it did`() {
        val places = listOf(place("home", visits = 40), place("spot", visits = 1, label = null), place("cafe", visits = 2))
        val features = overviewCollection(places, highlightKey = null, unmuted = setOf("home", "spot"))
            .features()!!.associateBy { it.getStringProperty("key") }

        assertEquals(true, features.getValue("cafe").getBooleanProperty("muted"))
        assertEquals(false, features.getValue("home").hasProperty("muted"))
        assertEquals(false, features.getValue("spot").hasProperty("muted"))
        assertEquals(false, features.getValue("spot").hasProperty("pinZoom"))
    }
}
