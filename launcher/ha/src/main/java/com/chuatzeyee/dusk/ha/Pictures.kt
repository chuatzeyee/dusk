package com.chuatzeyee.dusk.ha

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The last few pictures, in memory only: nothing from a camera or a player is ever written to the phone. */
class PictureCache<T : Any>(private val max: Int) {
    private val entries = object : LinkedHashMap<String, T>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, T>?): Boolean = size > max
    }

    @Synchronized operator fun get(key: String): T? = entries[key]
    @Synchronized operator fun set(key: String, value: T) { entries[key] = value }
    @Synchronized fun size(): Int = entries.size
}

private val shared = PictureCache<ImageBitmap>(max = 12)
private const val LONGEST_SIDE = 1280

/** Decodes a picture no larger than it needs to be. Null when the bytes are not a picture. */
private fun decode(bytes: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > LONGEST_SIDE) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}

/**
 * A picture from the server at [path] (a camera still, album art), or null until there is one. With [refreshMs]
 * it is fetched again that often, but only while this is on screen and the screen is in front.
 */
@Composable
internal fun rememberPicture(c: HaController, path: String?, refreshMs: Long = 0): State<ImageBitmap?> {
    val owner = LocalLifecycleOwner.current
    return produceState(initialValue = path?.let { shared[it] }, path, c.session) {
        if (path == null) { value = null; return@produceState }
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val picture = c.picture(path)?.let { bytes -> withContext(Dispatchers.Default) { decode(bytes) } }
                if (picture != null) { shared[path] = picture; value = picture }
                if (refreshMs <= 0) break
                delay(refreshMs)
            }
        }
    }
}
