package com.emusic.app.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.json.JSONArray
import org.json.JSONObject

/**
 * Última cola reproducida, guardada en el teléfono. Los reproductores normales
 * (Spotify, YouTube Music) al conectar Android Auto recuerdan lo último que sonaba y
 * lo muestran enseguida: portada, título y botones ⏮ ⏯ ⏭. eMusic arrancaba con la
 * cola vacía, así que Auto no tenía qué enseñar en la pantalla de reproducción (solo
 * la lista "Para ti") y ponía los botones genéricos ⏪10 ⏩10.
 *
 * Se guardan las [MAX_ITEMS] canciones alrededor de la actual, con lo mínimo para
 * mostrarlas (id, título, artista, carátula) y la posición.
 */
class LastQueueStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    data class Saved(val items: List<MediaItem>, val index: Int, val positionMs: Long)

    fun save(items: List<MediaItem>, currentIndex: Int, positionMs: Long) {
        if (items.isEmpty()) return
        val from = (currentIndex - MAX_ITEMS / 4).coerceAtLeast(0)
        val to = minOf(items.size, from + MAX_ITEMS)
        val json = JSONArray()
        for (i in from until to) {
            val it = items[i]
            val md = it.mediaMetadata
            json.put(
                JSONObject()
                    .put("id", it.mediaId)
                    .put("title", md.title?.toString().orEmpty())
                    .put("artist", md.artist?.toString().orEmpty())
                    .put("art", md.artworkUri?.toString().orEmpty())
            )
        }
        prefs.edit()
            .putString(KEY_ITEMS, json.toString())
            .putInt(KEY_INDEX, (currentIndex - from).coerceAtLeast(0))
            .putLong(KEY_POS, positionMs.coerceAtLeast(0L))
            .apply()
    }

    fun load(): Saved? = try {
        val raw = prefs.getString(KEY_ITEMS, null)
        if (raw == null) null else {
            val json = JSONArray(raw)
            val items = (0 until json.length()).map { i ->
                val o = json.getJSONObject(i)
                val id = o.getString("id")
                val art = o.optString("art")
                MediaItem.Builder()
                    .setMediaId(id)
                    .setUri(MusicService.placeholderUri(id))
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(o.optString("title"))
                            .setArtist(o.optString("artist"))
                            .setArtworkUri(if (art.isEmpty()) null else Uri.parse(art))
                            .setIsPlayable(true)
                            .setIsBrowsable(false)
                            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                            .build()
                    )
                    .build()
            }.filter { it.mediaId.isNotEmpty() }
            if (items.isEmpty()) null
            else Saved(items, prefs.getInt(KEY_INDEX, 0).coerceIn(0, items.size - 1), prefs.getLong(KEY_POS, 0L))
        }
    } catch (e: Exception) {
        null
    }

    private companion object {
        const val PREFS = "last_queue"
        const val KEY_ITEMS = "items"
        const val KEY_INDEX = "index"
        const val KEY_POS = "pos"
        const val MAX_ITEMS = 40
    }
}
