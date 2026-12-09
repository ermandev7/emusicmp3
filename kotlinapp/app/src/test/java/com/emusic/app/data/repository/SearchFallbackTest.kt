package com.emusic.app.data.repository

import com.emusic.app.data.api.Track
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test

class SearchFallbackTest {
    private fun t(id: String) = Track(title = id, videoIdFromJson = id)
    private var piCalls = 0

    @Test fun conResultadosDelMovilNoPreguntaALaPi() = runBlocking<Unit> {
        val r = searchPhoneFirst({ listOf(t("a")) }, { piCalls++; listOf(t("b")) })
        assertThat(r.map { it.videoId }).containsExactly("a")
        assertThat(piCalls).isEqualTo(0)
    }

    @Test fun siElMovilVieneVacioBuscaLaPi() = runBlocking<Unit> {
        val r = searchPhoneFirst({ emptyList() }, { listOf(t("b")) })
        assertThat(r.map { it.videoId }).containsExactly("b")
    }

    @Test fun siElMovilFallaBuscaLaPi() = runBlocking<Unit> {
        val r = searchPhoneFirst({ error("móvil sin red") }, { listOf(t("b")) })
        assertThat(r.map { it.videoId }).containsExactly("b")
    }

    @Test fun siFallanLosDosSeRelanzaElErrorDeLaPi() {
        val e = assertThrows(IllegalStateException::class.java) {
            runBlocking { searchPhoneFirst({ emptyList() }, { error("pi caída") }) }
        }
        assertThat(e).hasMessageThat().contains("pi caída")
    }

    @Test fun vaciosEnLosDosEsVacio() = runBlocking<Unit> {
        assertThat(searchPhoneFirst({ emptyList() }, { emptyList() })).isEmpty()
    }
}
