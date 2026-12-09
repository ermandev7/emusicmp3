package com.emusic.app.player

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.emusic.app.ui.setup.dataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Revisa cada sección de Android Auto (Más escuchadas, Favoritos, Para ti, Descargados):
 * que la lista tenga datos completos y sin repetidos, y que una muestra de canciones
 * ELEGIDAS de la lista (como al tocarlas en el coche) llegue a sonar de verdad.
 * Requiere red real. Suena audio en el móvil.
 */
@RunWith(AndroidJUnit4::class)
class SeccionesReproduccionTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val instr = InstrumentationRegistry.getInstrumentation()
    private lateinit var browser: MediaBrowser

    @Before fun connect() {
        runBlocking { context.dataStore.edit { it[stringPreferencesKey("user_id")] = "erman" } }
        val token = SessionToken(context, ComponentName(context, MusicService::class.java))
        val ref = AtomicReference<com.google.common.util.concurrent.ListenableFuture<MediaBrowser>>()
        instr.runOnMainSync { ref.set(MediaBrowser.Builder(context, token).buildAsync()) }
        browser = ref.get().get(20, TimeUnit.SECONDS)
    }

    @After fun release() {
        instr.runOnMainSync { browser.pause(); browser.release() }
    }

    private fun children(id: String): List<MediaItem> {
        val ref = AtomicReference<com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.LibraryResult<com.google.common.collect.ImmutableList<MediaItem>>>>()
        instr.runOnMainSync { ref.set(browser.getChildren(id, 0, 100, null)) }
        return ref.get().get(60, TimeUnit.SECONDS).value.orEmpty()
    }

    /** Toca la canción y espera hasta 30 s a que suene. Devuelve ms hasta sonar, o -1. */
    private fun tocar(item: MediaItem): Long {
        val t0 = System.currentTimeMillis()
        instr.runOnMainSync { browser.setMediaItems(listOf(item)); browser.prepare(); browser.play() }
        while (System.currentTimeMillis() - t0 < 30_000) {
            var playing = false
            var id = ""
            instr.runOnMainSync { playing = browser.isPlaying; id = browser.currentMediaItem?.mediaId.orEmpty() }
            if (playing) return System.currentTimeMillis() - t0
            Thread.sleep(400)
        }
        return -1
    }

    private fun revisa(nombre: String, id: String, muestra: Int, minimoOk: Double) {
        val items = children(id)
        Log.e("SECCION", "$nombre: ${items.size} canciones")
        assertThat(items).isNotEmpty()
        val sinTitulo = items.count { it.mediaMetadata.title.isNullOrBlank() }
        val sinArtista = items.count { it.mediaMetadata.artist.isNullOrBlank() }
        val sinPortada = items.count { it.mediaMetadata.artworkUri == null }
        val repetidos = items.size - items.map { it.mediaId }.toSet().size
        val noReproducibles = items.count { it.mediaMetadata.isPlayable != true }
        Log.e("SECCION", "$nombre: sinTitulo=$sinTitulo sinArtista=$sinArtista sinPortada=$sinPortada repetidos=$repetidos noReproducibles=$noReproducibles")
        assertThat(sinTitulo).isEqualTo(0)
        assertThat(repetidos).isEqualTo(0)
        assertThat(noReproducibles).isEqualTo(0)

        // Muestra repartida: primera, última y algunas intermedias.
        val idx = (0 until muestra).map { it * (items.size - 1) / maxOf(1, muestra - 1) }.distinct()
        var ok = 0
        idx.forEach { i ->
            val it = items[i]
            val ms = tocar(it)
            Log.e("SECCION", "$nombre #$i '${it.mediaMetadata.title}' (${it.mediaId.take(20)}) -> ${if (ms >= 0) "SUENA en $ms ms" else "NO SUENA"}")
            if (ms >= 0) ok++
        }
        assertThat(ok.toDouble() / idx.size).isAtLeast(minimoOk)
    }

    @Test fun masEscuchadas() = revisa("Más escuchadas", MusicService.MOST_PLAYED_ID, 5, 0.8)
    @Test fun favoritos() = revisa("Favoritos", MusicService.FAVORITES_ID, 6, 0.8)
    @Test fun paraTi() = revisa("Para ti", MusicService.RECOMMENDED_ID, 6, 0.8)
    @Test fun descargados() = revisa("Descargados", MusicService.DOWNLOADS_ID, 1, 1.0)
}
