package com.chuatzeyee.dusk.ha

/** The module's own line icons. How each is drawn is in Glyphs.kt; which one a thing gets is decided here. */
enum class Icon {
    BULB, FAN, THERMOMETER, SNOWFLAKE, FLAME, BLIND, LOCK, LOCK_OPEN, PLAY, PAUSE, NEXT, PREVIOUS, STOP, SPEAKER, CAMERA,
    PLUG, DOOR, MOTION, DROPLET, BATTERY, PERSON, HOUSE, SOFA, BED, ROOM, KITCHEN, DESK, BATH, SPARKLE, ROUTINE, VACUUM, TV,
    SUN, MOON, POWER, LEAVE, LEAF, ALERT, GEAR, MINUS, PLUS, UP, DOWN, MORE, GAUGE,
}

/**
 * Home Assistant's own icon names (`mdi:...`) by a word they contain, first match wins. This is how a room, a
 * routine or a device gets its picture when the owner chose one on the server. Nothing here names a household.
 */
private val MDI_WORDS: List<Pair<String, Icon>> = listOf(
    "lock-open" to Icon.LOCK_OPEN, "lock" to Icon.LOCK, "sofa" to Icon.SOFA, "couch" to Icon.SOFA, "bed" to Icon.BED,
    "sleep" to Icon.MOON, "night" to Icon.MOON, "moon" to Icon.MOON, "sunset" to Icon.SUN, "sunrise" to Icon.SUN, "sunny" to Icon.SUN,
    "white-balance-sunny" to Icon.SUN, "stove" to Icon.KITCHEN, "fridge" to Icon.KITCHEN, "silverware" to Icon.KITCHEN, "chef" to Icon.KITCHEN,
    "countertop" to Icon.KITCHEN, "coffee" to Icon.KITCHEN, "desk" to Icon.DESK, "laptop" to Icon.DESK, "monitor" to Icon.DESK,
    "shower" to Icon.BATH, "bath" to Icon.BATH, "toilet" to Icon.BATH, "exit" to Icon.LEAVE, "run" to Icon.LEAVE, "door" to Icon.DOOR,
    "garage" to Icon.DOOR, "home" to Icon.HOUSE, "house" to Icon.HOUSE, "power" to Icon.POWER, "movie" to Icon.TV, "television" to Icon.TV,
    "tv" to Icon.TV, "speaker" to Icon.SPEAKER, "music" to Icon.SPEAKER, "cast" to Icon.SPEAKER, "ceiling-fan" to Icon.FAN, "fan" to Icon.FAN,
    "air-conditioner" to Icon.SNOWFLAKE, "snowflake" to Icon.SNOWFLAKE, "fire" to Icon.FLAME, "radiator" to Icon.FLAME, "heat" to Icon.FLAME,
    "thermometer" to Icon.THERMOMETER, "thermostat" to Icon.THERMOMETER, "water" to Icon.DROPLET, "humid" to Icon.DROPLET,
    "blind" to Icon.BLIND, "curtain" to Icon.BLIND, "shutter" to Icon.BLIND, "window" to Icon.BLIND, "cctv" to Icon.CAMERA, "camera" to Icon.CAMERA,
    "doorbell" to Icon.CAMERA, "robot-vacuum" to Icon.VACUUM, "vacuum" to Icon.VACUUM, "plug" to Icon.PLUG, "socket" to Icon.PLUG,
    "outlet" to Icon.PLUG, "battery" to Icon.BATTERY, "motion" to Icon.MOTION, "walk" to Icon.MOTION, "account" to Icon.PERSON,
    "lamp" to Icon.BULB, "light" to Icon.BULB, "bulb" to Icon.BULB, "led" to Icon.BULB, "leaf" to Icon.LEAF, "air-filter" to Icon.LEAF,
    "air-purifier" to Icon.LEAF, "gauge" to Icon.GAUGE, "flash" to Icon.GAUGE, "play" to Icon.ROUTINE, "script" to Icon.ROUTINE,
    "palette" to Icon.SPARKLE, "star" to Icon.SPARKLE, "creation" to Icon.SPARKLE, "cog" to Icon.GEAR, "alert" to Icon.ALERT,
)

/** The icon for one of Home Assistant's icon names, or null when the name is not one we draw. */
fun iconForHint(hint: String?): Icon? {
    val name = hint?.trim()?.lowercase()?.removePrefix("mdi:")?.takeIf { it.isNotEmpty() } ?: return null
    return MDI_WORDS.firstOrNull { (word, _) -> word in name }?.second
}

private val SENSOR_ICONS = mapOf(
    "temperature" to Icon.THERMOMETER, "humidity" to Icon.DROPLET, "moisture" to Icon.DROPLET, "battery" to Icon.BATTERY,
    "power" to Icon.GAUGE, "energy" to Icon.GAUGE, "illuminance" to Icon.SUN, "pm25" to Icon.LEAF, "carbon_dioxide" to Icon.LEAF,
    "aqi" to Icon.LEAF, "door" to Icon.DOOR, "garage_door" to Icon.DOOR, "window" to Icon.BLIND, "opening" to Icon.DOOR,
    "motion" to Icon.MOTION, "occupancy" to Icon.MOTION, "presence" to Icon.PERSON, "smoke" to Icon.ALERT, "gas" to Icon.ALERT,
    "carbon_monoxide" to Icon.ALERT, "problem" to Icon.ALERT, "safety" to Icon.ALERT, "tamper" to Icon.ALERT, "lock" to Icon.LOCK,
)

private val DOMAIN_ICONS = mapOf(
    "light" to Icon.BULB, "switch" to Icon.PLUG, "input_boolean" to Icon.POWER, "fan" to Icon.FAN, "humidifier" to Icon.DROPLET,
    "cover" to Icon.BLIND, "camera" to Icon.CAMERA, "vacuum" to Icon.VACUUM, "scene" to Icon.SPARKLE, "script" to Icon.ROUTINE,
    "button" to Icon.ROUTINE, "input_button" to Icon.ROUTINE, "person" to Icon.PERSON, "input_select" to Icon.MORE,
)

/**
 * The picture for an entity. What the entity is doing comes first (a lock is open or closed, the climate cools or
 * heats), then the owner's own icon on the server, then what kind of sensor it is, then its domain.
 */
fun iconOf(e: Entity): Icon = when (e.domain) {
    "lock" -> if (e.state == "locked" || e.state == "locking") Icon.LOCK else Icon.LOCK_OPEN
    "climate" -> when (e.state) { "cool", "dry" -> Icon.SNOWFLAKE; "heat" -> Icon.FLAME; "fan_only" -> Icon.FAN; else -> iconForHint(e.icon) ?: Icon.THERMOMETER }
    "media_player" -> iconForHint(e.icon) ?: if (e.deviceClass == "tv") Icon.TV else Icon.SPEAKER
    "cover" -> iconForHint(e.icon) ?: if (e.deviceClass == "door" || e.deviceClass == "garage" || e.deviceClass == "gate") Icon.DOOR else Icon.BLIND
    "sensor", "binary_sensor" -> SENSOR_ICONS[e.deviceClass] ?: iconForHint(e.icon) ?: Icon.GAUGE
    "script", "scene" -> iconForHint(e.icon) ?: routineIcon(e.name) ?: DOMAIN_ICONS.getValue(e.domain)
    else -> iconForHint(e.icon) ?: DOMAIN_ICONS[e.domain] ?: Icon.MORE
}

/** A routine without an icon of its own is read by its name: morning, night, leaving, coming home, everything off. */
private fun routineIcon(name: String): Icon? {
    val n = name.lowercase()
    return when {
        "morning" in n || "wake" in n -> Icon.SUN
        "night" in n || "bed" in n || "sleep" in n -> Icon.MOON
        "leav" in n || "away" in n || "bye" in n -> Icon.LEAVE
        "off" in n -> Icon.POWER
        "home" in n || "arriv" in n || "welcome" in n -> Icon.HOUSE
        "movie" in n || "tv" in n || "film" in n -> Icon.TV
        else -> null
    }
}

/** Everyday words for rooms, in a few spellings. A room named anything else gets the plain room icon. */
private val ROOM_WORDS: List<Pair<String, Icon>> = listOf(
    "living" to Icon.SOFA, "lounge" to Icon.SOFA, "family" to Icon.SOFA, "sitting" to Icon.SOFA, "bed" to Icon.BED, "nursery" to Icon.BED,
    "guest" to Icon.BED, "kitchen" to Icon.KITCHEN, "dining" to Icon.KITCHEN, "pantry" to Icon.KITCHEN, "bath" to Icon.BATH,
    "toilet" to Icon.BATH, "shower" to Icon.BATH, "laundry" to Icon.BATH, "study" to Icon.DESK, "office" to Icon.DESK, "work" to Icon.DESK,
    "entrance" to Icon.DOOR, "hall" to Icon.DOOR, "door" to Icon.DOOR, "porch" to Icon.DOOR, "garage" to Icon.DOOR, "foyer" to Icon.DOOR,
    "garden" to Icon.LEAF, "balcony" to Icon.LEAF, "yard" to Icon.LEAF, "patio" to Icon.LEAF, "tv" to Icon.TV, "media" to Icon.TV,
)

/** The picture for a room, from the everyday word in its name. */
fun roomIcon(name: String): Icon {
    val n = name.lowercase()
    return ROOM_WORDS.firstOrNull { (word, _) -> word in n }?.second ?: Icon.ROOM
}
