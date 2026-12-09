package com.emusic.app.player

/**
 * Orden para sacar la URL de audio: primero el propio móvil ([primary]) y, si falla,
 * el servidor ([secondary]). Guarda un rato las URLs ya resueltas para no repetir
 * peticiones a YouTube (volver a una canción, reintentos, la siguiente precargada).
 */
class StreamUrlResolver(
    private val primary: suspend (String) -> String?,
    private val secondary: suspend (String) -> String?,
    private val onFallback: (String, Boolean) -> Unit = { _, _ -> },
    private val now: () -> Long = System::currentTimeMillis,
    private val ttlMs: Long = 20 * 60_000L,
) {
    private data class Entry(val url: String, val at: Long)

    private val cache = LinkedHashMap<String, Entry>()

    @Synchronized private fun cached(id: String): String? {
        val e = cache[id] ?: return null
        if (now() - e.at > ttlMs) { cache.remove(id); return null }
        return e.url
    }

    @Synchronized private fun remember(id: String, url: String) {
        cache[id] = Entry(url, now())
        while (cache.size > MAX_CACHE) cache.remove(cache.keys.first())
    }

    /** Olvida la URL de una canción (p. ej. si dejó de funcionar). */
    @Synchronized fun forget(id: String) { cache.remove(id) }

    suspend fun resolve(videoId: String): String? {
        if (videoId.isEmpty()) return null
        cached(videoId)?.let { return it }
        val fromPhone = runCatching { primary(videoId) }.getOrNull()
        if (!fromPhone.isNullOrEmpty()) { remember(videoId, fromPhone); return fromPhone }
        val fromServer = runCatching { secondary(videoId) }.getOrNull()
        onFallback(videoId, !fromServer.isNullOrEmpty())
        if (!fromServer.isNullOrEmpty()) remember(videoId, fromServer)
        return fromServer?.takeIf { it.isNotEmpty() }
    }

    private companion object { const val MAX_CACHE = 60 }
}
