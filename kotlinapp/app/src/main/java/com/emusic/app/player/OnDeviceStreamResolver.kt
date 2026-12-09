package com.emusic.app.player

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeService
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.util.concurrent.TimeUnit

/**
 * Saca la URL de audio de YouTube desde el propio móvil, con su IP, para cuando el
 * servidor no puede: YouTube bloquea de vez en cuando la IP de la Pi y entonces
 * ninguna canción nueva suena. El móvil (datos o wifi) no está bloqueado.
 *
 * Solo se usa como respaldo: si la Pi responde, se sigue usando la Pi.
 */
object OnDeviceStreamResolver {

    private const val TAG = "OnDeviceResolver"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val downloader = object : Downloader() {
        override fun execute(request: Request): Response {
            val body = request.dataToSend()?.toRequestBody()
            val builder = okhttp3.Request.Builder()
                .method(request.httpMethod(), body)
                .url(request.url())
            // El extractor manda sus propias cabeceras (User-Agent incluido).
            request.headers().forEach { (name, values) ->
                builder.removeHeader(name)
                values.forEach { builder.addHeader(name, it) }
            }
            client.newCall(builder.build()).execute().use { res ->
                if (res.code == 429) throw ReCaptchaException("YouTube pide verificación (429)", request.url())
                val text = res.body?.string()
                return Response(res.code, res.message, res.headers.toMultimap(), text, res.request.url.toString())
            }
        }
    }

    @Volatile private var started = false

    /** Prepara la librería (una sola vez). También la usa la búsqueda en el móvil. */
    fun ensureReady() = ensureStarted()

    @Synchronized
    private fun ensureStarted() {
        if (started) return
        NewPipe.init(downloader, Localization("es", "ES"))
        started = true
    }

    /** URL directa del mejor audio, o null si no se pudo. Bloquea: llamar fuera del hilo principal. */
    fun resolve(videoId: String): String? = try {
        ensureStarted()
        val info = StreamInfo.getInfo(
            ServiceList.YouTube as YoutubeService,
            "https://www.youtube.com/watch?v=$videoId"
        )
        info.audioStreams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !it.content.isNullOrEmpty() }
            .maxByOrNull { it.averageBitrate }
            ?.content
    } catch (e: Throwable) {
        Log.e(TAG, "No se pudo resolver $videoId en el móvil: ${e.message}")
        null
    }
}
