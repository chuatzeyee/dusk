package com.chuatzeyee.dusk

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.net.HttpURLConnection
import java.net.URL

// The small "glance" widgets: rain soon, bus arrivals, timer, alarm and note shortcuts. The reading
// of each answer is a pure function here; the fetching is at the bottom.

private fun JsonElement?.at(key: String) = (this as? JsonObject)?.get(key)
private fun JsonElement?.items() = (this as? JsonArray).orEmpty()
private fun JsonElement?.str() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonElement?.dbl() = (this as? JsonPrimitive)?.doubleOrNull

/** NEA's two hour forecast for the area nearest a place. [until] is when the forecast period ends, as "14:30". */
data class Nowcast(val area: String, val text: String, val until: String) {
    val wet: Boolean get() = WET.containsMatchIn(text)
    private companion object { val WET = Regex("rain|shower|thunder|drizzle", RegexOption.IGNORE_CASE) }
}

/** NEA's feed covers Singapore only, so rain alerts are offered only for a place inside it. */
fun inSingapore(lat: Double, lon: Double) = lat in 1.15..1.48 && lon in 103.6..104.1

/** Reads data.gov.sg's two-hr-forecast answer and picks the area nearest [lat], [lon]. Null if it cannot be read. */
fun parseNowcast(text: String, lat: Double, lon: Double): Nowcast? = runCatching {
    val data = Json.parseToJsonElement(text).at("data")
    val nearest = data.at("area_metadata").items().mapNotNull { a ->
        val name = a.at("name").str() ?: return@mapNotNull null
        val la = a.at("label_location").at("latitude").dbl() ?: return@mapNotNull null
        val lo = a.at("label_location").at("longitude").dbl() ?: return@mapNotNull null
        name to (la - lat) * (la - lat) + (lo - lon) * (lo - lon)
    }.minByOrNull { it.second }?.first ?: return@runCatching null
    val item = data.at("items").items().firstOrNull() ?: return@runCatching null
    val forecast = item.at("forecasts").items().firstOrNull { it.at("area").str() == nearest }?.at("forecast").str() ?: return@runCatching null
    val end = item.at("valid_period").at("end").str()?.substringAfter('T')?.take(5).orEmpty()
    Nowcast(nearest, forecast.take(40), end)
}.getOrNull()

data class Bus(val no: String, val minutes: Int)

/** Reads a bus arrival answer: each service with the minutes to its next bus, soonest first. */
fun parseBuses(text: String): List<Bus> = runCatching {
    Json.parseToJsonElement(text).at("services").items().mapNotNull { s ->
        val no = s.at("no").str()?.take(6) ?: return@mapNotNull null
        val ms = (s.at("next").at("duration_ms") as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
        Bus(no, (ms / 60_000).toInt().coerceIn(0, 999))
    }.sortedBy { it.minutes }
}.getOrDefault(emptyList())

/** "Bus 14 in 3 min, 151 in 7 min", from the two soonest. Null when nothing is coming. */
fun busLine(buses: List<Bus>): String? = buses.take(2).takeIf { it.isNotEmpty() }
    ?.joinToString(", ") { "${it.no} ${if (it.minutes == 0) "now" else "in ${it.minutes} min"}" }?.let { "Bus $it" }

/** A bus stop code is five digits. */
fun validStop(code: String) = code.matches(Regex("\\d{5}"))

private val TIMER = Regex("^(\\d{1,3})\\s*(m|min|mins|minute|minutes|h|hr|hrs|hour|hours)$", RegexOption.IGNORE_CASE)
private val ALARM = Regex("^alarm\\s+(\\d{1,2})(?:[:.]?(\\d{2}))?$", RegexOption.IGNORE_CASE)

/** "5m", "25 min", "2 hours" typed into search: the length in minutes, 1 to 600. Anything else is null. */
fun timerMinutes(query: String): Int? = TIMER.find(query.trim())?.let { m ->
    val n = m.groupValues[1].toInt() * if (m.groupValues[2].lowercase().startsWith("h")) 60 else 1
    n.takeIf { it in 1..600 }
}

/** "alarm 7:30", "alarm 0730", "alarm 7": hour and minute, or null. */
fun alarmTime(query: String): Pair<Int, Int>? {
    val q = query.trim()
    Regex("^alarm\\s+(\\d{2})(\\d{2})$", RegexOption.IGNORE_CASE).find(q)?.let { m ->
        return (m.groupValues[1].toInt() to m.groupValues[2].toInt()).takeIf { it.first in 0..23 && it.second in 0..59 }
    }
    val m = ALARM.find(q) ?: return null
    return (m.groupValues[1].toInt() to (m.groupValues[2].toIntOrNull() ?: 0)).takeIf { it.first in 0..23 && it.second in 0..59 }
}

/** A search that starts with a full stop is a note to keep: the text after it, or null. */
fun noteFrom(query: String): String? = query.takeIf { it.startsWith(".") }?.drop(1)?.trim()?.take(200)?.takeIf { it.isNotEmpty() }

const val MAX_NOTES = 30

/** Time left on a timer as "4:59" or "1:02:03"; "0:00" once it has passed. */
fun countdown(endsAt: Long, now: Long): String {
    val s = ((endsAt - now).coerceAtLeast(0) + 999) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** Minutes as "2:10" for the screen time figure. */
fun hoursMinutes(minutes: Int) = "%d:%02d".format(minutes / 60, minutes % 60)

/** Fetches the rain forecast and bus arrivals. Each keeps its last good answer if a fetch fails. */
class Glance {
    val rain = MutableStateFlow<Nowcast?>(null)
    val buses = MutableStateFlow<Map<String, List<Bus>>>(emptyMap())

    suspend fun refreshRain(lat: Double, lon: Double) = withContext(Dispatchers.IO) {
        if (!inSingapore(lat, lon)) { rain.value = null; return@withContext }
        runCatching { get("https://api-open.data.gov.sg/v2/real-time/api/two-hr-forecast") }
            .onFailure { Log.w(TAG, "rain forecast failed", it) }.getOrNull()?.let { rain.value = parseNowcast(it, lat, lon) }
    }

    // Arrivals come from arrivelah, a free community mirror of LTA's data that needs no
    // account. If it goes away, switch to LTA DataMall (needs the user's own AccountKey header).
    suspend fun refreshBuses(stops: List<String>) = withContext(Dispatchers.IO) {
        buses.value = stops.filter(::validStop).associateWith { stop ->
            runCatching { parseBuses(get("https://arrivelah2.busrouter.sg/?id=$stop")) }
                .onFailure { Log.w(TAG, "bus arrivals failed", it) }.getOrNull() ?: buses.value[stop].orEmpty()
        }
    }

    private fun get(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            check(connection.responseCode == 200) { "HTTP ${connection.responseCode}" }
            return String(connection.inputStream.use { it.readNBytes(600_000) })
        } finally {
            connection.disconnect()
        }
    }

    private companion object { const val TAG = "Dusk" }
}
