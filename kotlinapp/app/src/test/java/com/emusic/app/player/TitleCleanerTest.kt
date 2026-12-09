package com.emusic.app.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TitleCleanerTest {
    private fun c(t: String, a: String = "") = TitleCleaner.clean(t, a)

    @Test fun quitaParentesisDeRuido() {
        assertThat(c("Yenddi - Soldado Engañado (Video Oficial)")).isEqualTo("Yenddi - Soldado Engañado")
        assertThat(c("Migos - Straightenin (Official Video)")).isEqualTo("Migos - Straightenin")
        assertThat(c("Canción [Lyrics]")).isEqualTo("Canción")
        assertThat(c("Canción (Official Music Video) (4K)")).isEqualTo("Canción")
    }

    @Test fun cortaDespuesDeLaBarra() {
        assertThat(c("Grupo Play - Llora me llama │ Video Clip Oficial │ 2011")).isEqualTo("Grupo Play - Llora me llama")
        assertThat(c("Rock Mix | 70s 80s | Queen")).isEqualTo("Rock Mix")
    }

    @Test fun quitaRuidoAlFinalConGuion() {
        assertThat(c("Estocolmo - Official Lyric Video")).isEqualTo("Estocolmo")
        assertThat(c("Estocolmo - Video Oficial")).isEqualTo("Estocolmo")
    }

    @Test fun noTocaParentesisConInformacion() {
        assertThat(c("Canción (feat. Juan)")).isEqualTo("Canción (feat. Juan)")
        assertThat(c("Canción (Remix)")).isEqualTo("Canción (Remix)")
        assertThat(c("Canción (En Vivo)")).isEqualTo("Canción (En Vivo)")
    }

    @Test fun quitaElArtistaDelPrefijoSoloSiYaSeMuestraAparte() {
        assertThat(c("Bon Jovi - Always", "Bon Jovi")).isEqualTo("Always")
        assertThat(c("Bon Jovi - Always", "Bon Jovi & Friends")).isEqualTo("Always")
        assertThat(c("Bon Jovi - Always", "Otro canal")).isEqualTo("Bon Jovi - Always")
        assertThat(c("Bon Jovi - Always")).isEqualTo("Bon Jovi - Always")
    }

    @Test fun nuncaDevuelveVacio() {
        assertThat(c("(Official Video)")).isEqualTo("(Official Video)")
        assertThat(c("")).isEqualTo("")
        assertThat(c("  ")).isEqualTo("  ")
    }

    @Test fun titulosLimpiosNoCambian() {
        assertThat(c("Entre El Cielo, Vos y Yo", "Explosión Cumbiera")).isEqualTo("Entre El Cielo, Vos y Yo")
        assertThat(c("Knockin' On Heaven's Door", "Guns N' Roses")).isEqualTo("Knockin' On Heaven's Door")
    }
}
