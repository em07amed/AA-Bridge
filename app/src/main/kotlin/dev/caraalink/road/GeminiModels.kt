package dev.caraalink.road

/** Picks the model to read the licence with, from the names the API lists for this key. */
object GeminiModels {
    private val SKIP = listOf("lite", "tts", "image", "live", "audio", "embedding", "banana", "thinking", "exp", "preview", "computer", "robotics")

    /**
     * The newest plain "gemini-X.Y-flash" model (no lite, speech, image or preview variants);
     * failing that, the "gemini-flash-latest" alias, then any flash model; null when none.
     */
    fun pick(names: List<String>): String? {
        val flash = names.filter { it.startsWith("gemini-") && "flash" in it }
        val plain = flash.filter { n -> SKIP.none { it in n } }
        val versioned = plain.mapNotNull { n ->
            Regex("""^gemini-(\d+)(?:\.(\d+))?-flash(?:-\d+)?$""").find(n)?.let { m ->
                n to (m.groupValues[1].toInt() * 100 + (m.groupValues[2].toIntOrNull() ?: 0))
            }
        }
        return versioned.maxByOrNull { it.second }?.first
            ?: names.firstOrNull { it == "gemini-flash-latest" }
            ?: plain.firstOrNull()
            ?: flash.firstOrNull()
    }
}
