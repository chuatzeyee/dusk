package com.chuatzeyee.dusk

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class Headline(val source: String, val title: String, val link: String = "")

private const val MAX_FEED_BYTES = 1_500_000
private const val MAX_TITLE = 140
private const val PER_FEED = 12
private const val STALE_MS = 20 * 60_000L

private const val MAX_ITEMS_SCANNED = 40
private const val MAX_ITEM_CHARS = 8_000
private val ITEM_START = Regex("<(item|entry)\\b", RegexOption.IGNORE_CASE)
private val ITEM_END = Regex("</(item|entry)>", RegexOption.IGNORE_CASE)
private val TITLE = Regex("<title\\b[^>]*>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
private val RSS_LINK = Regex("<link\\b[^>]*>(.*?)</link>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
private val ATOM_LINK = Regex("<link\\b[^>]*href=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
private val ENTITY = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);")
private val NAMED = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ")

private fun text(raw: String): String {
    val inner = raw.trim().removePrefix("<![CDATA[").removeSuffix("]]>")
    val noTags = inner.replace(Regex("<[^>]+>"), "")
    val unescaped = ENTITY.replace(noTags) { m ->
        val e = m.groupValues[1]
        when {
            e.startsWith("#x") || e.startsWith("#X") -> e.drop(2).toIntOrNull(16)?.takeIf(Character::isValidCodePoint)?.let { String(Character.toChars(it)) }
            e.startsWith("#") -> e.drop(1).toIntOrNull()?.takeIf(Character::isValidCodePoint)?.let { String(Character.toChars(it)) }
            else -> NAMED[e]
        } ?: m.value
    }
    // Escaped markup (&lt;b&gt;) only becomes markup after unescaping, so strip once more.
    return unescaped.replace(Regex("<[^>]+>"), "").replace(Regex("\\s+"), " ").trim()
}

/**
 * Pulls headlines out of an RSS or Atom document by scanning for item titles. Deliberately not an
 * XML parser: nothing in a feed can make it fetch or expand anything, and a broken feed yields
 * fewer headlines rather than an error. The work is bounded whatever the feed contains: item
 * starts are found in one pass, only the first few are looked at, and each is cut to a fixed size.
 */
fun parseFeed(source: String, xml: String): List<Headline> {
    val starts = ITEM_START.findAll(xml).map { it.range.first }.take(MAX_ITEMS_SCANNED).toList()
    return starts.mapIndexedNotNull { i, start ->
        val end = minOf(starts.getOrNull(i + 1) ?: xml.length, start + MAX_ITEM_CHARS)
        val chunk = xml.substring(start, end)
        val close = ITEM_END.find(chunk) ?: return@mapIndexedNotNull null      // an item that never closes is not an item
        val item = chunk.substring(0, close.range.first)
        val title = TITLE.find(item)?.groupValues?.get(1)?.let(::text)?.take(MAX_TITLE).orEmpty()
        val link = (RSS_LINK.find(item)?.groupValues?.get(1)?.let(::text)?.takeIf { it.isNotEmpty() }
            ?: ATOM_LINK.find(item)?.groupValues?.get(1).orEmpty())
        if (title.isEmpty()) null else Headline(source, title, link.takeIf { it.startsWith("https://") || it.startsWith("http://") }.orEmpty())
    }.take(PER_FEED)
}

/** Takes one from each feed in turn, so no source crowds out the others. */
fun interleave(feeds: List<List<Headline>>): List<Headline> =
    (0 until (feeds.maxOfOrNull { it.size } ?: 0)).flatMap { i -> feeds.mapNotNull { it.getOrNull(i) } }

/** Headlines for the ticker: kept in memory, saved to a file so they are there at once after a restart. */
class News(context: Context) {
    private val file = File(context.filesDir, "headlines.json")
    private val json = Json { ignoreUnknownKeys = true }
    val headlines = MutableStateFlow<List<Headline>>(emptyList())
    private var fetchedAt = 0L
    private var fetchedFor = emptyList<String>()

    suspend fun load() = withContext(Dispatchers.IO) {
        if (headlines.value.isEmpty() && file.exists()) {
            runCatching { headlines.value = json.decodeFromString(ListSerializer(Headline.serializer()), file.readText()) }
                .onFailure { Log.w(TAG, "saved headlines unreadable", it) }
        }
    }

    /** Fetches when the saved set is older than twenty minutes or the chosen sources changed. Keeps the old set on failure. */
    suspend fun refresh(sources: List<String>, now: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        if (sources.isEmpty()) { headlines.value = emptyList(); return@withContext }
        if (sources == fetchedFor && now - fetchedAt < STALE_MS) return@withContext
        val feeds = sources.mapNotNull { id ->
            val (label, address) = FEEDS[id] ?: return@mapNotNull null
            runCatching { parseFeed(label, fetch(address)) }
                .onFailure { Log.w(TAG, "could not fetch $id", it) }.getOrNull()
        }
        val fresh = interleave(feeds)
        if (fresh.isEmpty()) return@withContext
        headlines.value = fresh
        fetchedAt = now
        fetchedFor = sources
        runCatching { file.writeText(json.encodeToString(ListSerializer(Headline.serializer()), fresh)) }
            .onFailure { Log.w(TAG, "could not save headlines", it) }
    }

    private fun fetch(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) news-ticker")
            check(connection.responseCode == 200) { "HTTP ${connection.responseCode}" }
            return String(connection.inputStream.use { it.readNBytes(MAX_FEED_BYTES) })
        } finally {
            connection.disconnect()
        }
    }

    private companion object { const val TAG = "Dusk" }
}
