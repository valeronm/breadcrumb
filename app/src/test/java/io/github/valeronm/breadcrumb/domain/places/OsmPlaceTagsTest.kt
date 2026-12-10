package io.github.valeronm.breadcrumb.domain.places

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsmPlaceTagsTest {

    private fun of(tag: String) = tag.split('=').let { (key, value) -> OsmPlaceTags.categoryOf(key, value) }

    private fun assertAll(expected: PlaceCategory?, vararg tags: String) {
        for (tag in tags) assertEquals(tag, expected, of(tag))
    }

    @Test fun `staple and specialty food shops are groceries, any other shop is shopping`() {
        assertAll(PlaceCategory.GROCERIES, "shop=supermarket", "shop=bakery", "shop=confectionery", "shop=wine")
        assertAll(PlaceCategory.SHOPPING, "shop=sports", "shop=mall", "shop=mobile_phone", "shop=toys", "shop=yarn")
    }

    @Test fun `a vacant unit or a ticket kiosk is nowhere anyone went`() {
        assertAll(null, "shop=vacant", "shop=ticket")
    }

    @Test fun `each tag reads as the category of what is done there`() {
        assertAll(PlaceCategory.FOOD, "amenity=restaurant", "amenity=fast_food", "amenity=cafe")
        assertAll(PlaceCategory.HEALTH, "amenity=hospital", "amenity=pharmacy", "healthcare=doctor")
        assertAll(PlaceCategory.SERVICES, "amenity=post_office", "office=government", "craft=tailor")
        assertAll(PlaceCategory.KIDS_SCHOOL, "amenity=school", "amenity=kindergarten")
        assertAll(PlaceCategory.SPORTS, "leisure=sports_centre", "leisure=pitch")
        assertAll(PlaceCategory.OUTDOORS, "leisure=park", "tourism=camp_site", "natural=beach", "natural=peak")
        assertAll(PlaceCategory.OUTDOORS, "natural=cave_entrance", "natural=tree")
        assertAll(PlaceCategory.SIGHTSEEING, "tourism=attraction", "tourism=museum", "historic=monastery")
        assertAll(PlaceCategory.TRAVEL, "tourism=hotel", "aeroway=aerodrome")
        assertAll(PlaceCategory.ENTERTAINMENT, "tourism=zoo", "leisure=water_park", "leisure=amusement_arcade")
        assertAll(PlaceCategory.ENTERTAINMENT, "amenity=cinema", "amenity=casino")
        assertAll(PlaceCategory.PARKING, "amenity=parking")
        assertAll(PlaceCategory.TRANSIT, "railway=station", "railway=subway_entrance", "amenity=ferry_terminal")
        assertAll(PlaceCategory.TRANSIT, "highway=bus_stop", "aerialway=station", "public_transport=platform")
        assertAll(PlaceCategory.GAS_STATION, "amenity=fuel")
        assertAll(PlaceCategory.SERVICE_AREA, "highway=services", "highway=rest_area")
    }

    @Test fun `a border crossing suggests nothing`() {
        assertNull(of("amenity=border_station"))
    }

    @Test fun `a street, a building or an unmapped amenity suggests nothing`() {
        assertAll(null, "highway=residential", "highway=footway", "building=roof", "amenity=recycling")
        assertAll(null, "boundary=protected_area", "information=board", "waterway=dock")
    }
}
