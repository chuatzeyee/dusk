package com.chuatzeyee.dusk

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

@Serializable data class Hour(val time: String, val temp: Double, val code: Int, val rain: Int)
@Serializable data class Day(val date: String, val code: Int, val max: Double, val min: Double, val rain: Int)

/** The weather for one place, in Celsius. [pm25] is fine particles in micrograms per cubic metre, when known. */
@Serializable
data class Forecast(
    val temp: Double, val code: Int, val isDay: Boolean, val feels: Double, val humidity: Int,
    val hours: List<Hour> = emptyList(), val days: List<Day> = emptyList(), val pm25: Double? = null, val fetchedAt: Long = 0,
)

@Serializable data class Place(val name: String, val detail: String, val lat: Double, val lon: Double)

/** What a weather code means, as the words on home and the icon to draw (WMO codes, as Open-Meteo reports them). */
fun skyWords(code: Int): String = when (code) {
    0 -> "Clear"
    1 -> "Mostly clear"
    2 -> "Partly cloudy"
    3 -> "Cloudy"
    45, 48 -> "Fog"
    in 51..57 -> "Drizzle"
    in 61..67 -> "Rain"
    in 71..77, 85, 86 -> "Snow"
    in 80..82 -> "Showers"
    95, 96, 99 -> "Thundery showers"
    else -> "Weather"
}

fun skyIcon(code: Int, isDay: Boolean = true): String = when (code) {
    0, 1 -> if (isDay) "sun" else "moon"
    2 -> if (isDay) "partly" else "cloud"
    3 -> "cloud"
    45, 48 -> "fog"
    in 51..67, in 80..82 -> "rain"
    in 71..77, 85, 86 -> "snow"
    95, 96, 99 -> "storm"
    else -> "cloud"
}

/** The usual bands for fine particles, in everyday words. */
fun airWords(pm25: Double): String = when {
    pm25 <= 12 -> "Air quality good"
    pm25 <= 35 -> "Air quality normal"
    pm25 <= 55 -> "Air quality poor"
    else -> "Air quality unhealthy"
}

fun degrees(celsius: Double, fahrenheit: Boolean): String = "${(if (fahrenheit) celsius * 9 / 5 + 32 else celsius).roundToInt()}\u00B0"

private fun JsonElement?.obj(key: String) = (this as? JsonObject)?.get(key)
private fun JsonElement?.num() = (this as? JsonPrimitive)?.doubleOrNull
private fun JsonElement?.int() = (this as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.roundToInt() }
private fun JsonElement?.list() = (this as? JsonArray).orEmpty()
private fun JsonElement?.text() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

/** Reads Open-Meteo's forecast answer. Anything missing that the home line needs makes it a failure; lists may be short. */
fun parseForecast(text: String, air: String? = null): Result<Forecast> = runCatching {
    val root = Json.parseToJsonElement(text)
    val now = root.obj("current")
    val hourly = root.obj("hourly")
    val daily = root.obj("daily")
    val times = hourly.obj("time").list()
    val dates = daily.obj("time").list()
    Forecast(
        temp = now.obj("temperature_2m").num() ?: error("no temperature"),
        code = now.obj("weather_code").int() ?: error("no weather code"),
        isDay = now.obj("is_day").int() != 0,
        feels = now.obj("apparent_temperature").num() ?: now.obj("temperature_2m").num()!!,
        humidity = now.obj("relative_humidity_2m").int() ?: 0,
        hours = times.indices.mapNotNull { i ->
            Hour(
                time = times[i].text()?.substringAfter('T')?.take(5) ?: return@mapNotNull null,
                temp = hourly.obj("temperature_2m").list().getOrNull(i).num() ?: return@mapNotNull null,
                code = hourly.obj("weather_code").list().getOrNull(i).int() ?: return@mapNotNull null,
                rain = hourly.obj("precipitation_probability").list().getOrNull(i).int() ?: 0,
            )
        }.take(12),
        days = dates.indices.mapNotNull { i ->
            Day(
                date = dates[i].text() ?: return@mapNotNull null,
                code = daily.obj("weather_code").list().getOrNull(i).int() ?: return@mapNotNull null,
                max = daily.obj("temperature_2m_max").list().getOrNull(i).num() ?: return@mapNotNull null,
                min = daily.obj("temperature_2m_min").list().getOrNull(i).num() ?: return@mapNotNull null,
                rain = daily.obj("precipitation_probability_max").list().getOrNull(i).int() ?: 0,
            )
        }.take(7),
        pm25 = air?.let { runCatching { Json.parseToJsonElement(it).obj("current").obj("pm2_5").num() }.getOrNull() },
    )
}

/** Reads Open-Meteo's place search answer. */
fun parsePlaces(text: String): List<Place> = runCatching {
    Json.parseToJsonElement(text).obj("results").list().mapNotNull { r ->
        Place(
            name = r.obj("name").text() ?: return@mapNotNull null,
            detail = listOfNotNull(r.obj("admin1").text(), r.obj("country").text()).distinct().joinToString(", "),
            lat = r.obj("latitude").num() ?: return@mapNotNull null,
            lon = r.obj("longitude").num() ?: return@mapNotNull null,
        )
    }
}.getOrDefault(emptyList())

/** A first guess at where the phone is, from its time zone alone ("Asia/Singapore" gives "Singapore"): no location permission. */
fun placeGuess(timeZoneId: String): String = timeZoneId.substringAfterLast('/').replace('_', ' ')

private const val STALE_MS = 30 * 60_000L
private const val MAX_BYTES = 400_000

/** Weather from Open-Meteo (free, no account, no key). Kept in memory and in a file so it is there at once after a restart. */
class Weather(context: Context) {
    private val file = File(context.filesDir, "weather.json")
    private val json = Json { ignoreUnknownKeys = true }
    val now = MutableStateFlow<Forecast?>(null)
    private var fetchedFor = ""

    suspend fun load() = withContext(Dispatchers.IO) {
        if (now.value == null && file.exists()) {
            runCatching { now.value = json.decodeFromString(Forecast.serializer(), file.readText()) }
                .onFailure { Log.w(TAG, "saved weather unreadable", it) }
        }
    }

    /** Fetches when the saved forecast is over half an hour old or the place changed. Keeps the old one on failure. */
    suspend fun refresh(lat: Double, lon: Double, time: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        val key = "%.3f,%.3f".format(lat, lon)
        if (key == fetchedFor && time - (now.value?.fetchedAt ?: 0) < STALE_MS) return@withContext
        val where = "latitude=$lat&longitude=$lon"
        val fresh = runCatching {
            val forecast = get("https://api.open-meteo.com/v1/forecast?$where&current=temperature_2m,weather_code,is_day,relative_humidity_2m,apparent_temperature" +
                "&hourly=temperature_2m,weather_code,precipitation_probability&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=6&forecast_hours=7")
            val air = runCatching { get("https://air-quality-api.open-meteo.com/v1/air-quality?$where&current=pm2_5") }.getOrNull()
            parseForecast(forecast, air).getOrThrow().copy(fetchedAt = time)
        }.onFailure { Log.w(TAG, "could not fetch weather", it) }.getOrNull() ?: return@withContext
        now.value = fresh
        fetchedFor = key
        runCatching { file.writeText(json.encodeToString(Forecast.serializer(), fresh)) }.onFailure { Log.w(TAG, "could not save weather", it) }
    }

    suspend fun search(name: String): List<Place> = withContext(Dispatchers.IO) {
        if (name.isBlank()) return@withContext emptyList()
        runCatching {
            parsePlaces(get("https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(name.trim().take(60), "UTF-8")}&count=6&language=en&format=json"))
        }.onFailure { Log.w(TAG, "place search failed", it) }.getOrDefault(emptyList())
    }

    private fun get(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            check(connection.responseCode == 200) { "HTTP ${connection.responseCode}" }
            return String(connection.inputStream.use { it.readNBytes(MAX_BYTES) })
        } finally {
            connection.disconnect()
        }
    }

    private companion object { const val TAG = "Dusk" }
}
