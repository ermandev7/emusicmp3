package com.emusic.app.player

/**
 * Quita el ruido que YouTube mete en los títulos ("(Official Video)", "│ Video Clip
 * Oficial │ 2011", "- Lyric Video"...) para que en el coche y en la notificación se lea
 * solo el nombre de la canción. Si al limpiar no queda nada, se devuelve el original.
 */
object TitleCleaner {

    private const val NOISE = "official|oficial|video|vídeo|videoclip|audio|lyric|lyrics|letra|visualizer|" +
        "visualiser|hd|hq|4k|clip|music|musical|m/v|mv|con letra|with lyrics|remastered|remasterizado"

    private val noiseOnly = Regex("""^(?:$NOISE|[\s,&+/.-])+$""", RegexOption.IGNORE_CASE)
    private val bracketGroup = Regex("""\s*[(\[]([^)\]]*)[)\]]""")
    private val trailingNoise = Regex("""\s*[-–—]\s*(?:(?:$NOISE)\s*)+$""", RegexOption.IGNORE_CASE)
    private val pipes = Regex("""\s+[│|‖]\s+""")
    private val spaces = Regex("""\s{2,}""")

    fun clean(title: String, artist: String = ""): String {
        var t = title.trim()
        if (t.isEmpty()) return title

        // "Canción │ Video Clip Oficial │ 2011 ..." → lo primero.
        val first = pipes.split(t, limit = 2).first().trim()
        if (first.length >= 3) t = first

        // (Official Video), [Lyrics], (Video Clip Oficial)... solo si TODO el paréntesis es ruido.
        t = bracketGroup.replace(t) { m -> if (noiseOnly.matches(m.groupValues[1].trim())) "" else m.value }
        t = trailingNoise.replace(t, "")
        t = spaces.replace(t, " ").trim().trimEnd('-', '–', '—', ' ')

        // "Artista - Canción" cuando el artista ya se muestra aparte.
        val a = artist.trim()
        val dash = t.indexOf(" - ")
        if (a.length >= 3 && dash >= 3) {
            val prefix = t.substring(0, dash).trim()
            val rest = t.substring(dash + 3).trim()
            if (rest.isNotEmpty() && (prefix.equals(a, true) || a.contains(prefix, true))) t = rest
        }
        return t.ifBlank { title.trim() }
    }
}
