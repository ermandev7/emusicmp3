package com.emusic.app.player

import android.content.ComponentName
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertWithMessage
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * De punta a punta: con el servidor "caído" (forzado), una canción nueva tiene que
 * sonar usando el audio sacado en el propio móvil.
 */
class OnDeviceFallbackPlaybackTest {

    private val instr = InstrumentationRegistry.getInstrumentation()
    private val context = instr.targetContext
    private lateinit var controller: MediaController

    @Before
    fun connect() {
        MusicService.forceOnDeviceResolve = true
        val token = SessionToken(context, ComponentName(context, MusicService::class.java))
        val ref = AtomicReference<com.google.common.util.concurrent.ListenableFuture<MediaController>>()
        instr.runOnMainSync { ref.set(MediaController.Builder(context, token).buildAsync()) }
        controller = ref.get().get(20, TimeUnit.SECONDS)
    }

    @After
    fun release() {
        MusicService.forceOnDeviceResolve = false
        instr.runOnMainSync { controller.pause(); controller.release() }
    }

    @Test
    fun conElServidorCaido_laCancionSuenaConElRespaldoDelMovil() {
        val item = MediaItem.Builder()
            .setMediaId("TVVNfrkkvKA")
            .setUri(MusicService.placeholderUri("TVVNfrkkvKA"))
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Prueba respaldo").setIsPlayable(true).build())
            .build()
        instr.runOnMainSync {
            controller.setMediaItems(listOf(item))
            controller.prepare()
            controller.play()
        }

        var playing = false
        var position = 0L
        var error: String? = null
        var state = -1
        var pwr = false
        var suppression = -1
        val deadline = System.currentTimeMillis() + 45_000
        while (System.currentTimeMillis() < deadline) {
            instr.runOnMainSync {
                playing = controller.isPlaying
                position = controller.currentPosition
                error = controller.playerError?.errorCodeName
                state = controller.playbackState
                pwr = controller.playWhenReady
                suppression = controller.playbackSuppressionReason
            }
            if (error != null || (playing && position > 1_500)) break
            // Si el audio ya está listo pero nadie le dio a play (p.ej. se restauró la
            // última cola en pausa justo después), se vuelve a pedir.
            if (state == Player.STATE_READY && !pwr) instr.runOnMainSync { controller.play() }
            Thread.sleep(500)
        }
        val log = File(context.filesDir, "auto_diag.log").takeIf { it.exists() }?.readLines()
            ?.filter { it.contains("Respaldo") || it.contains("Error") || it.contains("Salto") || it.contains("Sin URL") }
            ?.takeLast(6).orEmpty()
        val estado = "state=$state(1idle2buf3ready4end) playWhenReady=$pwr suppress=$suppression error=$error playing=$playing pos=$position log=$log"
        assertWithMessage(estado).that(error).isNull()
        assertWithMessage(estado).that(playing).isTrue()
        assertWithMessage(estado).that(position).isGreaterThan(1_500L)
        assertWithMessage(estado).that(log.any { it.contains("Respaldo en el móvil para TVVNfrkkvKA: OK") }).isTrue()
    }
}
