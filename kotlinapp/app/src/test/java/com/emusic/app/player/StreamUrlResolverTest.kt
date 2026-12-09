package com.emusic.app.player

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

class StreamUrlResolverTest {

    private var phoneCalls = 0
    private var serverCalls = 0
    private var clock = 0L

    private fun resolver(phone: (String) -> String?, server: (String) -> String?) = StreamUrlResolver(
        primary = { phoneCalls++; phone(it) },
        secondary = { serverCalls++; server(it) },
        now = { clock },
        ttlMs = 1_000,
    )

    @Test fun usaElMovilYNoPreguntaALaPi() = runBlocking {
        val r = resolver({ "phone:$it" }, { "pi:$it" })
        assertThat(r.resolve("a")).isEqualTo("phone:a")
        assertThat(serverCalls).isEqualTo(0)
    }

    @Test fun siElMovilFallaUsaLaPi() = runBlocking {
        val r = resolver({ null }, { "pi:$it" })
        assertThat(r.resolve("a")).isEqualTo("pi:a")
        assertThat(phoneCalls).isEqualTo(1)
        assertThat(serverCalls).isEqualTo(1)
    }

    @Test fun siElMovilLanzaExcepcionUsaLaPi() = runBlocking {
        val r = resolver({ error("boom") }, { "pi:$it" })
        assertThat(r.resolve("a")).isEqualTo("pi:a")
    }

    @Test fun siFallanLosDosDevuelveNull() = runBlocking {
        val r = resolver({ null }, { null })
        assertThat(r.resolve("a")).isNull()
    }

    @Test fun lasVaciasCuentanComoFallo() = runBlocking {
        val r = resolver({ "" }, { "pi" })
        assertThat(r.resolve("a")).isEqualTo("pi")
    }

    @Test fun repetirUnaCancionUsaLaCacheYCaduca() = runBlocking {
        val r = resolver({ "phone:$it" }, { null })
        r.resolve("a"); r.resolve("a")
        assertThat(phoneCalls).isEqualTo(1)
        clock = 2_000
        r.resolve("a")
        assertThat(phoneCalls).isEqualTo(2)
    }

    @Test fun forgetObligaAPedirDeNuevo() = runBlocking {
        val r = resolver({ "phone:$it" }, { null })
        r.resolve("a"); r.forget("a"); r.resolve("a")
        assertThat(phoneCalls).isEqualTo(2)
    }

    @Test fun idVacioNoPreguntaANadie() = runBlocking {
        val r = resolver({ "x" }, { "y" })
        assertThat(r.resolve("")).isNull()
        assertThat(phoneCalls + serverCalls).isEqualTo(0)
    }

    @Test fun forgetObligaAPedirUnaUrlNueva() = runBlocking {
        var n = 0
        val r = resolver({ "phone${++n}" }, { "pi" })
        assertThat(r.resolve("a")).isEqualTo("phone1")
        assertThat(r.resolve("a")).isEqualTo("phone1")
        r.forget("a")
        assertThat(r.resolve("a")).isEqualTo("phone2")
    }

    @Test fun preferServerPreguntaPrimeroALaPiUnaSolaVez() = runBlocking {
        val r = resolver({ "phone:$it" }, { "pi:$it" })
        assertThat(r.resolve("a")).isEqualTo("phone:a")
        r.preferServer("a")
        assertThat(r.resolve("a")).isEqualTo("pi:a")
        r.forget("a")
        assertThat(r.resolve("a")).isEqualTo("phone:a")
    }

    @Test fun preferServerSiLaPiFallaVuelveAlMovil() = runBlocking {
        val r = resolver({ "phone:$it" }, { null })
        r.preferServer("a")
        assertThat(r.resolve("a")).isEqualTo("phone:a")
    }
}
