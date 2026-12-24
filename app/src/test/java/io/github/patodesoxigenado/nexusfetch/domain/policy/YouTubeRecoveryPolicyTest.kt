package io.github.patodesoxigenado.nexusfetch.domain.policy

import io.github.patodesoxigenado.nexusfetch.domain.model.Platform
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class YouTubeRecoveryPolicyTest {

    @Test
    fun `fallback extractor args use visionos and avoid broken android_vr client`() {
        assertTrue(YouTubeRecoveryPolicy.FALLBACK_EXTRACTOR_ARGS.contains("visionos"))
        assertFalse(YouTubeRecoveryPolicy.FALLBACK_EXTRACTOR_ARGS.contains("android_vr"))
    }

    @Test
    fun `shouldRunAutoUpdate respects 24h cooldown without locking out missing checks`() {
        val now = 1_760_000_000_000L
        assertTrue(YouTubeRecoveryPolicy.shouldRunAutoUpdate("2026.12.12", 0L, now, force = false))
        assertTrue(YouTubeRecoveryPolicy.shouldRunAutoUpdate(null, now - 1_000L, now, force = false))
        assertTrue(YouTubeRecoveryPolicy.shouldRunAutoUpdate("2026.12.12", now - 1_000L, now, force = true))
        assertTrue(
            YouTubeRecoveryPolicy.shouldRunAutoUpdate(
                installedVersion = "2026.11.23",
                lastCheckEpochMs = now - YouTubeRecoveryPolicy.AUTO_UPDATE_INTERVAL_MS,
                nowEpochMs = now,
                force = false,
            ),
        )
        assertFalse(
            YouTubeRecoveryPolicy.shouldRunAutoUpdate(
                installedVersion = "2026.12.12",
                lastCheckEpochMs = now - 60_000L,
                nowEpochMs = now,
                force = false,
            ),
        )
    }

    @Test
    fun `isRecoverableError detects modern YouTube EJS SABR PO token and QuickJS errors`() {
        assertTrue(YouTubeRecoveryPolicy.isRecoverableError("ERROR: unable to download video data: HTTP Error 403: Forbidden"))
        assertTrue(YouTubeRecoveryPolicy.isRecoverableError("YouTube may have enabled the SABR-only streaming experiment"))
        assertTrue(YouTubeRecoveryPolicy.isRecoverableError("PO Token was not provided for this client"))
        assertTrue(YouTubeRecoveryPolicy.isRecoverableError("Error running QuickJS process (returncode: 1)"))
        assertTrue(YouTubeRecoveryPolicy.isRecoverableError("WARNING: n challenge solving failed"))
        assertTrue(YouTubeRecoveryPolicy.isRecoverableError("ERROR: Requested format is not available"))
        assertTrue(YouTubeRecoveryPolicy.isRecoverableError("Sign in to confirm you're not a bot"))
        assertFalse(YouTubeRecoveryPolicy.isRecoverableError("Disk full: no space left on device"))
    }

    @Test
    fun `formatDownloadError returns clear Portuguese diagnostic messages`() {
        val botMsg = YouTubeRecoveryPolicy.formatDownloadError(
            "ERROR: Sign in to confirm you're not a bot",
            Platform.YOUTUBE,
        )
        assertTrue(botMsg.contains("anti-bot"))

        val sabrMsg = YouTubeRecoveryPolicy.formatDownloadError(
            "WARNING: SABR-only streaming\nERROR: HTTP Error 403: Forbidden",
            Platform.YOUTUBE,
        )
        assertTrue(sabrMsg.contains("HTTP 403/SABR"))

        val qjsMsg = YouTubeRecoveryPolicy.formatDownloadError(
            "Error running QuickJS process (returncode: 1)",
            Platform.YOUTUBE,
        )
        assertTrue(qjsMsg.contains("proteção do YouTube"))

        val privateMsg = YouTubeRecoveryPolicy.formatDownloadError(
            "ERROR: [youtube] abc: Private video",
            Platform.YOUTUBE,
        )
        assertTrue(privateMsg.contains("privado ou indisponível"))

        val genericMsg = YouTubeRecoveryPolicy.formatDownloadError(
            "WARNING: something\nERROR: Unexpected extractor crash",
            Platform.INSTAGRAM,
        )
        assertEquals("Falha durante o download: ERROR: Unexpected extractor crash", genericMsg)
    }
}
