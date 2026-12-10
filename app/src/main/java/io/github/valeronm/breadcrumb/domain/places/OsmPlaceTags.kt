package io.github.valeronm.breadcrumb.domain.places

/**
 * The category an OpenStreetMap tag suggests for a place, offered as a chip and never written
 * unasked. A tag says what a spot *is*, and [PlaceCategory] is what the user goes there for, so
 * the mapping answers only where the two usually agree: no tag suggests [PlaceCategory.HOME],
 * [PlaceCategory.WORK] or [PlaceCategory.FRIENDS_FAMILY], and a tag that rarely names somewhere
 * anyone went — a street, a building, a border crossing — suggests nothing.
 *
 * A search for a name can return a neighbor sharing it, which is why the category only leads the
 * suggested chips.
 */
object OsmPlaceTags {

    /** Whole tags, read before [BY_KEY]: they carve exceptions out of a key's default. */
    private val BY_TAG: Map<String, PlaceCategory?> = buildMap {
        fun put(category: PlaceCategory?, key: String, vararg values: String) {
            for (value in values) put("$key=$value", category)
        }
        put(
            PlaceCategory.GROCERIES, "shop",
            "supermarket", "convenience", "greengrocer", "bakery", "butcher", "confectionery", "deli",
            "seafood", "cheese", "dairy", "pastry", "coffee", "tea", "wine", "alcohol", "beverages",
            "frozen_food", "health_food", "farm",
        )
        put(null, "shop", "vacant", "ticket")
        put(PlaceCategory.FOOD, "amenity", "restaurant", "cafe", "fast_food", "bar", "pub")
        put(PlaceCategory.HEALTH, "amenity", "doctors", "dentist", "hospital", "clinic", "pharmacy")
        put(PlaceCategory.SERVICES, "amenity", "bank", "post_office", "townhall")
        put(PlaceCategory.SERVICES, "office", "government")
        put(PlaceCategory.KIDS_SCHOOL, "amenity", "school", "kindergarten")
        put(PlaceCategory.SPORTS, "leisure", "sports_centre", "fitness_centre", "stadium", "pitch")
        put(PlaceCategory.OUTDOORS, "leisure", "park", "nature_reserve")
        put(PlaceCategory.OUTDOORS, "tourism", "camp_site")
        put(PlaceCategory.SIGHTSEEING, "tourism", "attraction", "museum", "viewpoint")
        put(PlaceCategory.TRAVEL, "tourism", "hotel", "hostel", "guest_house")
        put(PlaceCategory.TRAVEL, "aeroway", "aerodrome")
        put(PlaceCategory.ENTERTAINMENT, "tourism", "zoo", "theme_park", "aquarium")
        put(PlaceCategory.ENTERTAINMENT, "leisure", "water_park", "amusement_arcade", "bowling_alley")
        put(PlaceCategory.ENTERTAINMENT, "amenity", "cinema", "theatre", "casino", "concert_hall", "nightclub")
        put(PlaceCategory.PARKING, "amenity", "parking")
        put(PlaceCategory.TRANSIT, "railway", "station", "halt", "subway_entrance", "tram_stop")
        put(PlaceCategory.TRANSIT, "amenity", "bus_station", "ferry_terminal")
        put(PlaceCategory.TRANSIT, "highway", "bus_stop")
        put(PlaceCategory.TRANSIT, "aerialway", "station")
        put(PlaceCategory.GAS_STATION, "amenity", "fuel")
        put(PlaceCategory.SERVICE_AREA, "highway", "services", "rest_area")
    }

    /** Keys whose every value reads as one category. */
    private val BY_KEY: Map<String, PlaceCategory> = mapOf(
        "shop" to PlaceCategory.SHOPPING,
        "healthcare" to PlaceCategory.HEALTH,
        "craft" to PlaceCategory.SERVICES,
        "natural" to PlaceCategory.OUTDOORS,
        "historic" to PlaceCategory.SIGHTSEEING,
        "public_transport" to PlaceCategory.TRANSIT,
    )

    fun categoryOf(key: String, value: String): PlaceCategory? {
        val tag = "$key=$value"
        return if (tag in BY_TAG) BY_TAG[tag] else BY_KEY[key]
    }
}
