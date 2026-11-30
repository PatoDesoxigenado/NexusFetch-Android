package io.github.patodesoxigenado.nexusfetch.ui

import io.github.patodesoxigenado.nexusfetch.data.engine.FfmpegProcessExecutor
import io.github.patodesoxigenado.nexusfetch.data.engine.YoutubeDlEngine
import io.github.patodesoxigenado.nexusfetch.data.local.datastore.SettingsRepository
import io.github.patodesoxigenado.nexusfetch.data.local.storage.MediaStorePublisher
import io.github.patodesoxigenado.nexusfetch.data.local.storage.WorkDirCleaner
import io.github.patodesoxigenado.nexusfetch.data.remote.GitHubUpdateClient
import io.github.patodesoxigenado.nexusfetch.data.telemetry.NetworkGuard
import io.github.patodesoxigenado.nexusfetch.data.telemetry.NexusLogger
import io.github.patodesoxigenado.nexusfetch.domain.model.AppSettings
import io.github.patodesoxigenado.nexusfetch.domain.model.JobModule
import io.github.patodesoxigenado.nexusfetch.domain.model.MediaType
import io.github.patodesoxigenado.nexusfetch.domain.model.PublishedMedia
import io.github.patodesoxigenado.nexusfetch.ui.screens.settings.SettingsViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @TempDir
    lateinit var tempDir: File

    @BeforeEach
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildViewModel(
        publisher: MediaStorePublisher = mockk(relaxed = true),
        workDirCleaner: WorkDirCleaner = mockk(relaxed = true),
        logger: NexusLogger = mockk(relaxed = true),
    ): SettingsViewModel {
        val settingsRepo = mockk<SettingsRepository> {
            every { settings } returns flowOf(AppSettings())
        }
        val ffmpeg = mockk<FfmpegProcessExecutor> {
            every { isAvailable() } returns true
        }
        return SettingsViewModel(
            settingsRepository = settingsRepo,
            youtubeDlEngine = mockk<YoutubeDlEngine>(relaxed = true),
            ffmpegExecutor = ffmpeg,
            gitHubUpdateClient = mockk<GitHubUpdateClient>(relaxed = true),
            networkGuard = mockk<NetworkGuard>(relaxed = true),
            publisher = publisher,
            workDirCleaner = workDirCleaner,
            logger = logger,
        )
    }

    @Test
    fun `downloadLogsToDevice success sets non-error logFeedback without altering statusMessage`() = runTest {
        val workDir = File(tempDir, "work").apply { mkdirs() }
        val snapshotFile = File(workDir, "snapshot.log").apply { writeText("log line") }
        val workDirCleaner = mockk<WorkDirCleaner>(relaxed = true) {
            every { createJobWorkDir(any()) } returns workDir
        }
        val logger = mockk<NexusLogger>(relaxed = true) {
            every { hasLogs() } returns true
            every { copyLogSnapshotTo(any()) } returns snapshotFile
        }
        val publisher = mockk<MediaStorePublisher>()
        coEvery { publisher.publishLogFile(any(), any()) } returns PublishedMedia(
            uriString = "content://media/external/downloads/123",
            fileName = "nexusfetch_logs_20261130.log",
            mimeType = "text/plain",
            sizeBytes = 8L,
            module = JobModule.DOWNLOADER,
            mediaType = MediaType.VIDEO,
        )

        val vm = buildViewModel(publisher = publisher, workDirCleaner = workDirCleaner, logger = logger)
        vm.downloadLogsToDevice()
        advanceUntilIdle()

        val state = vm.actionStatus.value
        assertFalse(state.isSavingLogs)
        assertNull(state.statusMessage)
        val feedback = state.logFeedback
        assertNotNull(feedback)
        assertFalse(feedback!!.isError)
        assertTrue(feedback.detail.contains("Download/NexusFetch/nexusfetch_logs_20261130.log"))
    }

    @Test
    fun `downloadLogsToDevice failure when snapshot is null sets error logFeedback`() = runTest {
        val workDir = File(tempDir, "work").apply { mkdirs() }
        val workDirCleaner = mockk<WorkDirCleaner>(relaxed = true) {
            every { createJobWorkDir(any()) } returns workDir
        }
        val logger = mockk<NexusLogger>(relaxed = true) {
            every { hasLogs() } returns false
            every { copyLogSnapshotTo(any()) } returns null
        }

        val vm = buildViewModel(workDirCleaner = workDirCleaner, logger = logger)
        vm.downloadLogsToDevice()
        advanceUntilIdle()

        val state = vm.actionStatus.value
        assertFalse(state.isSavingLogs)
        val feedback = state.logFeedback
        assertNotNull(feedback)
        assertTrue(feedback!!.isError)
        assertEquals("Nenhum log registrado ainda.", feedback.detail)
    }

    @Test
    fun `dismissLogFeedback clears current logFeedback`() = runTest {
        val logger = mockk<NexusLogger>(relaxed = true)
        val vm = buildViewModel(logger = logger)

        vm.clearLogs()
        assertNotNull(vm.actionStatus.value.logFeedback)

        vm.dismissLogFeedback()
        assertNull(vm.actionStatus.value.logFeedback)
    }

    @Test
    fun `clearLogs wipes local logs resets log flags and emits confirmation logFeedback`() = runTest {
        val logger = mockk<NexusLogger>(relaxed = true) {
            every { hasLogs() } returns true
            every { readRecentLines() } returns listOf("line 1", "line 2")
        }
        val vm = buildViewModel(logger = logger)

        vm.loadLogs()
        assertTrue(vm.actionStatus.value.logsLoaded)
        assertEquals(2, vm.actionStatus.value.recentLogs.size)

        vm.clearLogs()

        verify(exactly = 1) { logger.clearLogs() }
        val state = vm.actionStatus.value
        assertTrue(state.recentLogs.isEmpty())
        assertFalse(state.logsLoaded)
        assertFalse(state.hasLogFile)
        assertNull(state.statusMessage)
        val feedback = state.logFeedback
        assertNotNull(feedback)
        assertFalse(feedback!!.isError)
    }
}
