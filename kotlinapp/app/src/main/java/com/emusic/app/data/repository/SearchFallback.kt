package com.emusic.app.data.repository

import com.emusic.app.data.api.Track

/**
 * Busca primero con [phone] (la IP del propio móvil) y, si falla o no devuelve nada,
 * con [server] (la Pi). Si los dos fallan se relanza el error de la Pi; si la Pi
 * responde vacío, el resultado es vacío.
 */
suspend fun searchPhoneFirst(
    phone: suspend () -> List<Track>,
    server: suspend () -> List<Track>,
    onFallback: (usedServer: Boolean) -> Unit = {},
): List<Track> {
    val fromPhone = try { phone() } catch (e: Exception) { emptyList() }
    if (fromPhone.isNotEmpty()) return fromPhone
    var serverError: Throwable? = null
    val fromServer = try { server() } catch (e: Exception) { serverError = e; emptyList() }
    onFallback(fromServer.isNotEmpty())
    if (fromServer.isEmpty() && serverError != null) throw serverError
    return fromServer
}
