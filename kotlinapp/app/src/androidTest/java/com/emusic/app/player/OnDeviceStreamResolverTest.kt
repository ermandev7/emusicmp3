package com.emusic.app.player

import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Test

/** Necesita Internet: comprueba que el móvil saca el audio por sí solo (sin la Pi). */
class OnDeviceStreamResolverTest {

    @Test
    fun resuelveUnaCancionYLaUrlSirveAudio() {
        val url = OnDeviceStreamResolver.resolve("TVVNfrkkvKA")
        assertThat(url).isNotNull()
        assertThat(url).startsWith("https://")

        val res = OkHttpClient().newCall(
            Request.Builder().url(url!!).header("Range", "bytes=0-1023").build()
        ).execute()
        res.use {
            assertThat(it.code).isAnyOf(200, 206)
            assertThat(it.header("Content-Type").orEmpty()).startsWith("audio/")
        }
    }
}
