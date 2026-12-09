package com.emusic.app.player

import android.content.ComponentName
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaLibraryService.LibraryParams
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
 * Replica lo que hace Android Auto con la tarjeta "Para ti" de su pantalla de
 * inicio: pide la raíz de sugerencias (isSuggested) y espera canciones
 * REPRODUCIBLES, no carpetas. Antes se devolvía la raíz normal y la tarjeta se
 * quedaba en "Contenido no disponible".
 *
 * Requiere red real (la API en la Pi). Solo lee: no reproduce ni escribe nada.
 */
@RunWith(AndroidJUnit4::class)
class AndroidAutoBrowseTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val instr = InstrumentationRegistry.getInstrumentation()
    private lateinit var browser: MediaBrowser

    @Before
    fun connect() {
        // Usuario con historial, para que haya algo que sugerir.
        runBlocking { context.dataStore.edit { it[stringPreferencesKey("user_id")] = TEST_USER } }
        val token = SessionToken(context, ComponentName(context, MusicService::class.java))
        val ref = AtomicReference<com.google.common.util.concurrent.ListenableFuture<MediaBrowser>>()
        instr.runOnMainSync { ref.set(MediaBrowser.Builder(context, token).buildAsync()) }
        browser = ref.get().get(20, TimeUnit.SECONDS)
    }

    @After
    fun release() {
        instr.runOnMainSync { browser.release() }
    }

    private fun <T> onMain(block: () -> com.google.common.util.concurrent.ListenableFuture<T>): T {
        val ref = AtomicReference<com.google.common.util.concurrent.ListenableFuture<T>>()
        instr.runOnMainSync { ref.set(block()) }
        return ref.get().get(60, TimeUnit.SECONDS)
    }

    @Test
    fun raizDeSugerencias_devuelveCancionesReproducibles() {
        val suggested = LibraryParams.Builder().setSuggested(true).build()
        val root = onMain { browser.getLibraryRoot(suggested) }
        assertThat(root.resultCode).isEqualTo(LibraryResult.RESULT_SUCCESS)
        assertThat(root.value!!.mediaId).isEqualTo(MusicService.SUGGESTED_ID)

        val children = onMain { browser.getChildren(root.value!!.mediaId, 0, 30, suggested) }
        assertThat(children.resultCode).isEqualTo(LibraryResult.RESULT_SUCCESS)
        val items = children.value!!
        assertThat(items).isNotEmpty()
        items.forEach {
            assertThat(it.mediaMetadata.isPlayable).isTrue()
            assertThat(it.mediaMetadata.title?.toString()).isNotEmpty()
        }

        // Paginación: Android Auto puede pedir la tarjeta por páginas.
        val page0 = onMain { browser.getChildren(root.value!!.mediaId, 0, 3, suggested) }.value!!
        val page1 = onMain { browser.getChildren(root.value!!.mediaId, 1, 3, suggested) }.value!!
        assertThat(page0.map { it.mediaId }).isEqualTo(items.take(3).map { it.mediaId })
        assertThat(page1.map { it.mediaId }).isEqualTo(items.drop(3).take(3).map { it.mediaId })

        // El registro de diagnóstico anota lo que pidió el "coche".
        val log = java.io.File(context.filesDir, "auto_diag.log").readText()
        assertThat(log).contains("-> SUGGESTED")
        assertThat(log).contains("getChildren 'SUGGESTED'")
    }

    @Test
    fun raizNormal_sigueSiendoLasCarpetas() {
        val root = onMain { browser.getLibraryRoot(null) }
        assertThat(root.value!!.mediaId).isEqualTo(MusicService.ROOT_ID)
        val children = onMain { browser.getChildren(MusicService.ROOT_ID, 0, 30, null) }
        assertThat(children.value!!.map { it.mediaId }).contains(MusicService.RECOMMENDED_ID)
    }

    @Test
    fun raiz_tieneSoloMasEscuchadasFavoritosParaTiYDescargados() {
        val children = onMain { browser.getChildren(MusicService.ROOT_ID, 0, 30, null) }
        val items = children.value!!
        assertThat(items.map { it.mediaMetadata.title.toString() })
            .containsExactly("Más escuchadas", "Favoritos", "Para ti", "Descargados").inOrder()
        assertThat(items.map { it.mediaId }).containsExactly(
            MusicService.MOST_PLAYED_ID, MusicService.FAVORITES_ID,
            MusicService.RECOMMENDED_ID, MusicService.DOWNLOADS_ID
        ).inOrder()
        // Todas se pueden abrir (Descargados puede estar vacía, pero no dar error).
        items.forEach { folder ->
            val res = onMain { browser.getChildren(folder.mediaId, 0, 100, null) }
            assertThat(res.resultCode).isEqualTo(androidx.media3.session.LibraryResult.RESULT_SUCCESS)
        }
    }

    @Test
    fun conUnaSolaCancion_siguienteSigueDisponible() {
        // Sin "siguiente" disponible, Android Auto cambia ⏮ ⏭ por ⏪10 ⏩10.
        val item = androidx.media3.common.MediaItem.Builder().setMediaId("dQw4w9WgXcQ").build()
        instr.runOnMainSync { browser.setMediaItems(listOf(item)) }
        var hasNext = true
        var nextAvailable = false
        var count = 0
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            instr.runOnMainSync {
                count = browser.mediaItemCount
                hasNext = browser.hasNextMediaItem()
                nextAvailable = browser.isCommandAvailable(androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT)
            }
            if (count == 1) break
            Thread.sleep(200)
        }
        assertThat(count).isEqualTo(1)
        assertThat(hasNext).isFalse()
        assertThat(nextAvailable).isTrue()

        // Sin retroceder/avanzar 10 s: si se anuncian, Android Auto en el coche pone
        // ⏪10 ⏩10 en lugar de ⏮ ⏭.
        var seekBack = true
        var seekForward = true
        var previous = false
        instr.runOnMainSync {
            seekBack = browser.isCommandAvailable(androidx.media3.common.Player.COMMAND_SEEK_BACK)
            seekForward = browser.isCommandAvailable(androidx.media3.common.Player.COMMAND_SEEK_FORWARD)
            previous = browser.isCommandAvailable(androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS)
        }
        assertThat(seekBack).isFalse()
        assertThat(seekForward).isFalse()
        assertThat(previous).isTrue()
        instr.runOnMainSync { browser.clearMediaItems() }
    }

    @Test
    fun siguienteConColaAgotada_traeMasCancionesYSalta() {
        // Una canción sola, sin reproducir (no escribe historial): "siguiente" debe
        // pedir más al modo radio y saltar a la primera que llegue.
        val item = androidx.media3.common.MediaItem.Builder()
            .setMediaId("vqyRbmmy4r0")
            .setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder()
                    .setTitle("Que Fue Lo Que Me Hiciste").setArtist("Dalvin La Melodia").build()
            )
            .build()
        instr.runOnMainSync { browser.setMediaItems(listOf(item)) }
        Thread.sleep(1_000)
        instr.runOnMainSync { browser.seekToNext() }

        var count = 0
        var index = 0
        val deadline = System.currentTimeMillis() + 30_000 // la API tarda 5-7 s
        while (System.currentTimeMillis() < deadline) {
            instr.runOnMainSync {
                count = browser.mediaItemCount
                index = browser.currentMediaItemIndex
            }
            if (count > 1 && index == 1) break
            Thread.sleep(500)
        }
        assertThat(count).isGreaterThan(1)
        assertThat(index).isEqualTo(1)
        instr.runOnMainSync { browser.clearMediaItems() }
    }

    @Test
    fun protocoloAntiguo_comoAndroidAuto_sugerenciasReproducibles() {
        // Android Auto no usa el cliente de Media3 sino android.media.browse.MediaBrowser
        // con EXTRA_SUGGESTED en los rootHints; Media3 lo traduce. Se prueba esa vía.
        val hints = android.os.Bundle().apply {
            putBoolean(android.service.media.MediaBrowserService.BrowserRoot.EXTRA_SUGGESTED, true)
        }
        val connected = java.util.concurrent.CountDownLatch(1)
        var failed = false
        lateinit var legacy: android.media.browse.MediaBrowser
        instr.runOnMainSync {
            legacy = android.media.browse.MediaBrowser(
                context,
                ComponentName(context, MusicService::class.java),
                object : android.media.browse.MediaBrowser.ConnectionCallback() {
                    override fun onConnected() = connected.countDown()
                    override fun onConnectionFailed() { failed = true; connected.countDown() }
                },
                hints
            )
            legacy.connect()
        }
        assertThat(connected.await(20, TimeUnit.SECONDS)).isTrue()
        assertThat(failed).isFalse()

        var rootId = ""
        var rootSuggested = false
        instr.runOnMainSync {
            rootId = legacy.root
            rootSuggested = legacy.extras?.getBoolean(
                android.service.media.MediaBrowserService.BrowserRoot.EXTRA_SUGGESTED) == true
        }
        assertThat(rootId).isEqualTo(MusicService.SUGGESTED_ID)
        assertThat(rootSuggested).isTrue()

        val loaded = java.util.concurrent.CountDownLatch(1)
        var children: List<android.media.browse.MediaBrowser.MediaItem> = emptyList()
        instr.runOnMainSync {
            legacy.subscribe(rootId, object : android.media.browse.MediaBrowser.SubscriptionCallback() {
                override fun onChildrenLoaded(
                    parentId: String,
                    items: MutableList<android.media.browse.MediaBrowser.MediaItem>
                ) {
                    children = items.toList()
                    loaded.countDown()
                }
            })
        }
        assertThat(loaded.await(60, TimeUnit.SECONDS)).isTrue()
        instr.runOnMainSync { legacy.disconnect() }

        assertThat(children).isNotEmpty()
        children.forEach {
            assertThat(it.isPlayable).isTrue()
            assertThat(it.description.title?.toString()).isNotEmpty()
        }
        // Android Auto pinta el artista con el SUBTÍTULO de la descripción: si falta,
        // en la lista solo se ve el nombre de la canción.
        // En "Para ti" el artista va también en el título (la tarjeta del inicio solo
        // dibuja el título): "Canción · Artista".
        children.forEach {
            val artista = it.description.subtitle.toString()
            assertThat(it.description.title.toString().lowercase()).contains(artista.lowercase())
        }
        android.util.Log.d("AutoTest", "Para ti: " + children.take(5).joinToString { "'${it.description.title}' | '${it.description.subtitle}' | desc='${it.description.description}'" })
        children.forEach {
            assertThat(it.description.subtitle?.toString()).isNotEmpty()
        }

        // Carátulas: Android Auto solo carga content:// (no https). Deben venir así y
        // poder abrirse (el provider descarga y cachea la imagen).
        val withArt = children.mapNotNull { it.description.iconUri }
        assertThat(withArt).isNotEmpty()
        withArt.forEach { assertThat(it.scheme).isEqualTo("content") }
        val bytes = context.contentResolver.openInputStream(withArt.first())!!.use { it.readBytes() }
        assertThat(bytes.size).isGreaterThan(1000)
    }

    @Test
    fun sesionDelSistema_reservaAnteriorSiguienteYSinRetrocederAvanzar() {
        // Lo que lee Android Auto: la sesión del sistema (android.media.session), no
        // la API de Media3. Con una canción en la cola, como en el coche.
        val item = androidx.media3.common.MediaItem.Builder().setMediaId("dQw4w9WgXcQ").build()
        instr.runOnMainSync { browser.setMediaItems(listOf(item)) }

        val connected = java.util.concurrent.CountDownLatch(1)
        lateinit var legacy: android.media.browse.MediaBrowser
        instr.runOnMainSync {
            legacy = android.media.browse.MediaBrowser(
                context, ComponentName(context, MusicService::class.java),
                object : android.media.browse.MediaBrowser.ConnectionCallback() {
                    override fun onConnected() = connected.countDown()
                }, null
            )
            legacy.connect()
        }
        assertThat(connected.await(20, TimeUnit.SECONDS)).isTrue()

        var extras: android.os.Bundle? = null
        var psExtras: android.os.Bundle? = null
        var actions = 0L
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            instr.runOnMainSync {
                val c = android.media.session.MediaController(context, legacy.sessionToken)
                extras = c.extras
                psExtras = c.playbackState?.extras
                actions = c.playbackState?.actions ?: 0L
            }
            if (actions != 0L) break
            Thread.sleep(300)
        }
        instr.runOnMainSync { legacy.disconnect(); browser.clearMediaItems() }

        // Android Auto lee las marcas de reserva en los extras de la sesión O en los del
        // PlaybackState; basta con que estén en uno de los dos.
        fun marca(k: String) = extras?.getBoolean(k) == true || psExtras?.getBoolean(k) == true
        android.util.Log.d("AutoTest", "extras=$extras psExtras=$psExtras actions=$actions")
        assertThat(marca("android.media.playback.ALWAYS_RESERVE_SPACE_FOR.ACTION_SKIP_TO_PREVIOUS")).isTrue()
        assertThat(marca("android.media.playback.ALWAYS_RESERVE_SPACE_FOR.ACTION_SKIP_TO_NEXT")).isTrue()
        val ps = android.media.session.PlaybackState::class.java
        assertThat(actions and android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT).isNotEqualTo(0L)
        assertThat(actions and android.media.session.PlaybackState.ACTION_SKIP_TO_PREVIOUS).isNotEqualTo(0L)
        assertThat(actions and android.media.session.PlaybackState.ACTION_REWIND).isEqualTo(0L)
        assertThat(actions and android.media.session.PlaybackState.ACTION_FAST_FORWARD).isEqualTo(0L)
        assertThat(ps).isNotNull()
    }

    @Test
    fun alConectar_recuerdaLaUltimaCancionYMuestraSusBotones() {
        // Como un reproductor normal: al conectar Android Auto, lo último que sonaba ya
        // está cargado (portada/título) y con ⏮ ⏭, sin que el usuario haya abierto la app.
        val item = androidx.media3.common.MediaItem.Builder()
            .setMediaId("dQw4w9WgXcQ")
            .setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder()
                    .setTitle("Cancion de prueba").setArtist("Artista de prueba").build()
            )
            .build()
        instr.runOnMainSync { browser.setMediaItems(listOf(item)) }
        Thread.sleep(1_500) // el servicio guarda la cola al cambiar de pista
        instr.runOnMainSync { browser.release() }

        // Se mata el servicio (como cuando Android lo libera) y se vuelve a conectar.
        // (force-stop mataría también este proceso de test: se para solo el servicio).
        context.stopService(android.content.Intent(context, MusicService::class.java))
        Thread.sleep(3_000)

        val token = SessionToken(context, ComponentName(context, MusicService::class.java))
        val ref = AtomicReference<com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.MediaController>>()
        instr.runOnMainSync { ref.set(androidx.media3.session.MediaController.Builder(context, token).buildAsync()) }
        val c = ref.get().get(20, TimeUnit.SECONDS)
        var title = ""
        var count = 0
        var next = false
        var back = true
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            instr.runOnMainSync {
                count = c.mediaItemCount
                title = c.mediaMetadata.title?.toString().orEmpty()
                next = c.isCommandAvailable(androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT)
                back = c.isCommandAvailable(androidx.media3.common.Player.COMMAND_SEEK_BACK)
            }
            if (count > 0) break
            Thread.sleep(300)
        }
        instr.runOnMainSync { c.release() }
        assertThat(count).isGreaterThan(0)
        assertThat(title).isEqualTo("Cancion de prueba")
        assertThat(next).isTrue()
        assertThat(back).isFalse()
    }

    private companion object { const val TEST_USER = "erman" }
}
