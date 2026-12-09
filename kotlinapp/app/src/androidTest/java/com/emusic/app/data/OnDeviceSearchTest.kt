package com.emusic.app.data

import com.emusic.app.data.repository.OnDeviceSearch
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Necesita Internet: el móvil busca canciones por sí solo (sin la Pi). */
class OnDeviceSearchTest {
    @Test
    fun buscaCancionesConLaIpDelMovil() {
        val tracks = OnDeviceSearch.search("J Cole Middle Child")
        assertThat(tracks).isNotEmpty()
        tracks.forEach {
            assertThat(it.videoId).isNotEmpty()
            assertThat(it.title).isNotEmpty()
        }
    }
}
