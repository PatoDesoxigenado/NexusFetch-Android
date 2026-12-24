package io.github.patodesoxigenado.nexusfetch.domain.policy

import io.github.patodesoxigenado.nexusfetch.domain.model.Platform

/**
 * Pure Kotlin policy governing yt-dlp auto-update cooldowns, recoverable YouTube error detection,
 * JS-less fallback player clients, and human-friendly diagnostic error formatting.
 */
object YouTubeRecoveryPolicy {

    const val FALLBACK_EXTRACTOR_ARGS = "youtube:player_client=visionos,web_embedded"
    const val AUTO_UPDATE_INTERVAL_MS = 86_400_000L

    private const val MAX_ERROR_SNIPPET_LENGTH = 160

    private val recoverableMarkers = listOf(
        "403",
        "forbidden",
        "http error 400",
        "http error 429",
        "i/o operation on closed file",
        "sign in to confirm",
        "nsig",
        "n challenge",
        "challenge solving",
        "js challenge",
        "quickjs",
        "ejs",
        "sabr",
        "po token",
        "gvs",
        "unable to extract",
        "player response",
        "requested format is not available",
        "no video formats found",
        "only images are available",
        "timed out",
        "connection reset",
    )

    fun isRecoverableError(message: String?): Boolean {
        val lower = message.orEmpty().lowercase()
        return recoverableMarkers.any { lower.contains(it) }
    }

    fun shouldRunAutoUpdate(
        installedVersion: String?,
        lastCheckEpochMs: Long,
        nowEpochMs: Long,
        force: Boolean,
    ): Boolean {
        if (force || installedVersion.isNullOrBlank() || lastCheckEpochMs <= 0L) {
            return true
        }
        val elapsedMs = nowEpochMs - lastCheckEpochMs
        return elapsedMs !in 0L until AUTO_UPDATE_INTERVAL_MS
    }

    fun formatDownloadError(rawMessage: String?, platform: Platform?): String {
        val snippet = extractErrorSnippet(rawMessage)
        val lower = rawMessage.orEmpty().lowercase()

        if (platform == Platform.YOUTUBE) {
            return when {
                lower.contains("sign in to confirm") || lower.contains("bot") ->
                    "YouTube solicitou verificação anti-bot nesta rede. Tente novamente em instantes ou troque de rede (Wi-Fi/4G)."
                lower.contains("private video") || lower.contains("video unavailable") || lower.contains("unavailable") ->
                    "Este vídeo do YouTube está privado ou indisponível."
                lower.contains("403") || lower.contains("forbidden") || lower.contains("sabr") || lower.contains("po token") ->
                    "YouTube recusou o download (HTTP 403/SABR). Atualize o yt-dlp nos Ajustes e tente novamente."
                lower.contains("quickjs") || lower.contains("n challenge") || lower.contains("challenge") ->
                    "Falha ao decodificar proteção do YouTube. Atualize o yt-dlp nos Ajustes e tente novamente."
                else -> "Falha no download do YouTube: $snippet"
            }
        }
        return "Falha durante o download: $snippet"
    }

    private fun extractErrorSnippet(rawMessage: String?): String {
        val raw = rawMessage.orEmpty().trim()
        if (raw.isEmpty()) return "erro desconhecido."
        val errorLine = raw.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("ERROR:", ignoreCase = true) }
        val chosen = (errorLine ?: raw)
            .replace(Regex("""\s+"""), " ")
            .trim()
        return if (chosen.length > MAX_ERROR_SNIPPET_LENGTH) {
            "${chosen.take(MAX_ERROR_SNIPPET_LENGTH)}..."
        } else {
            chosen
        }
    }
}
