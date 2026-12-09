package com.emusic.app.data.repository

import android.util.Log
import com.emusic.app.data.api.Track
import com.emusic.app.player.OnDeviceStreamResolver
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/**
 * Búsqueda de canciones hecha desde el propio móvil (IP del móvil), para cuando la Pi
 * no puede buscar. Devuelve [Track] como los de la Pi.
 */
object OnDeviceSearch {

    private const val TAG = "OnDeviceSearch"

    /** Bloquea: llamar fuera del hilo principal. Vacío si no se pudo. */
    fun search(query: String, limit: Int = 25): List<Track> = try {
        OnDeviceStreamResolver.ensureReady()
        val service = ServiceList.YouTube
        val handler = service.searchQHFactory.fromQuery(
            query, listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS), ""
        )
        SearchInfo.getInfo(service, handler).relatedItems
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { it.toTrack() }
            .take(limit)
    } catch (e: Throwable) {
        Log.e(TAG, "No se pudo buscar '$query' en el móvil: ${e.message}")
        emptyList()
    }

    private fun StreamInfoItem.toTrack(): Track? {
        val id = url.substringAfter("v=", "").substringBefore("&")
        if (id.isEmpty()) return null
        return Track(
            title = name,
            uploaderName = uploaderName,
            thumbnail = thumbnails.firstOrNull()?.url,
            duration = duration.coerceAtLeast(0).toInt(),
            url = "/watch?v=$id",
            videoIdFromJson = id
        )
    }
}
