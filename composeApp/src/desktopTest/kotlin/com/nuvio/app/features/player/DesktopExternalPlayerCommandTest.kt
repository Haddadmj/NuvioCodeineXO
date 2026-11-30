package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopExternalPlayerCommandTest {
    private val userAgent = "Mozilla/5.0 (Macintosh) AppleWebKit/537.36 (KHTML, like Gecko)"
    private val request = ExternalPlayerPlaybackRequest(
        sourceUrl = "https://cdn.example/video.mkv?a=1,2",
        title = "Show",
        season = 1,
        episode = 2,
        resumePositionMs = 90_500L,
        sourceHeaders = mapOf("User-Agent" to userAgent, "Referer" to "https://ref.example/", "X-Token" to "a\r\nb"),
        subtitles = listOf(
            SubtitleInput("https://subs.example/en.srt", "English", "en"),
            SubtitleInput("https://subs.example/ar.srt", "Arabic", "ar"),
        ),
    )

    @Test
    fun mpvGetsOneFlagPerValueAndUrlLast() {
        assertEquals(
            listOf(
                "/opt/homebrew/bin/mpv",
                "--force-media-title=Show - S01E02",
                "--start=90",
                "--user-agent=$userAgent",
                "--referrer=https://ref.example/",
                "--http-header-fields-append=X-Token: ab",
                "--sub-file=https://subs.example/en.srt",
                "--sub-file=https://subs.example/ar.srt",
                "https://cdn.example/video.mkv?a=1,2",
            ),
            buildDesktopExternalPlayerCommand("mpv", "/opt/homebrew/bin/mpv", request),
        )
    }

    @Test
    fun iinaPrefixesMpvOptionsAndIgnoresStdin() {
        val command = buildDesktopExternalPlayerCommand("iina", "iina-cli", request)!!
        assertEquals(listOf("iina-cli", "--no-stdin"), command.take(2))
        assertTrue("--mpv-user-agent=$userAgent" in command)
        assertTrue("--mpv-sub-file=https://subs.example/ar.srt" in command)
        assertEquals(request.sourceUrl, command.last())
    }

    @Test
    fun vlcPassesReferrerUserAgentAndFirstSubtitle() {
        assertEquals(
            listOf(
                "VLC",
                "--meta-title=Show - S01E02",
                "--start-time=90",
                "--http-user-agent=$userAgent",
                "--http-referrer=https://ref.example/",
                "--sub-file=https://subs.example/en.srt",
                "https://cdn.example/video.mkv?a=1,2",
            ),
            buildDesktopExternalPlayerCommand("vlc", "VLC", request),
        )
    }

    @Test
    fun infuseOpensEncodedCallbackUrl() {
        val command = buildDesktopExternalPlayerCommand("infuse", "/Applications/Infuse.app", request)!!
        assertEquals("/usr/bin/open", command[0])
        assertTrue(command[1].startsWith("infuse://x-callback-url/play?url=https%3A%2F%2Fcdn.example%2Fvideo.mkv"))
        assertTrue("&sub=https%3A%2F%2Fsubs.example%2Fen.srt" in command[1])
    }

    @Test
    fun rejectsUrlsThatCouldBeParsedAsOptions() {
        assertNull(buildDesktopExternalPlayerCommand("mpv", "mpv", request.copy(sourceUrl = "--script=/tmp/x.lua")))
        assertNull(buildDesktopExternalPlayerCommand("vlc", "VLC", request.copy(sourceUrl = ":lua-intf=x")))
        val command = buildDesktopExternalPlayerCommand(
            "mpv",
            "mpv",
            request.copy(subtitles = listOf(SubtitleInput("--sub-file=x", "bad", "en"))),
        )!!
        assertTrue(command.none { it.startsWith("--sub-file") })
    }
}
