package com.nuvio.app.features.player

import io.ktor.http.encodeURLParameter
import java.awt.Desktop
import java.io.File
import java.net.URI

private data class DesktopExternalPlayerIntent(
    val request: ExternalPlayerPlaybackRequest,
    val playerId: String?,
)

private data class DesktopExternalPlayerSpec(
    val id: String,
    val name: String,
    // Returns the executable (or app bundle) to launch, or null when the player is not installed.
    val locate: () -> String?,
)

private val isMacDesktop = System.getProperty("os.name").orEmpty().contains("mac", ignoreCase = true)

private fun macApp(name: String): String? =
    listOf("/Applications", "${System.getProperty("user.home")}/Applications")
        .map { File(it, "$name.app") }
        .firstOrNull { it.isDirectory }
        ?.path

// Ordered by preference: the first installed player is the default.
private val macExternalPlayerSpecs = listOf(
    DesktopExternalPlayerSpec("iina", "IINA") {
        macApp("IINA")?.let { "$it/Contents/MacOS/iina-cli" }?.takeIf { File(it).canExecute() }
    },
    DesktopExternalPlayerSpec("mpv", "mpv") {
        (listOf("/opt/homebrew/bin/mpv", "/usr/local/bin/mpv") + listOfNotNull(macApp("mpv")?.let { "$it/Contents/MacOS/mpv" }))
            .firstOrNull { File(it).canExecute() }
    },
    DesktopExternalPlayerSpec("vlc", "VLC") {
        macApp("VLC")?.let { "$it/Contents/MacOS/VLC" }?.takeIf { File(it).canExecute() }
    },
    DesktopExternalPlayerSpec("infuse", "Infuse") { macApp("Infuse 7") ?: macApp("Infuse") },
)

internal actual object ExternalPlayerPlatform {
    private const val systemPlayerId = "system"

    private fun installedSpecs(): List<Pair<DesktopExternalPlayerSpec, String>> =
        if (isMacDesktop) macExternalPlayerSpecs.mapNotNull { spec -> spec.locate()?.let { spec to it } } else emptyList()

    actual fun defaultPlayerId(): String? = installedSpecs().firstOrNull()?.first?.id ?: systemPlayerId

    actual fun availablePlayers(): List<ExternalPlayerApp> =
        installedSpecs().map { (spec, _) -> ExternalPlayerApp(spec.id, spec.name) } +
            ExternalPlayerApp(systemPlayerId, "System default")

    actual fun open(
        request: ExternalPlayerPlaybackRequest,
        playerId: String?,
    ): ExternalPlayerOpenResult {
        val opened = if (playerId == systemPlayerId) {
            openUri(request.sourceUrl)
        } else {
            val installed = installedSpecs()
            // Synced ids may come from another platform or an uninstalled player: use the default instead.
            val (spec, executable) = installed.firstOrNull { it.first.id == playerId }
                ?: installed.firstOrNull()
                ?: return if (openUri(request.sourceUrl)) ExternalPlayerOpenResult.Opened else ExternalPlayerOpenResult.Failed
            val command = buildDesktopExternalPlayerCommand(spec.id, executable, request)
            command != null && runCatching {
                // Discard output: a long-running player blocks once an unread pipe fills.
                ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start()
            }.isSuccess
        }
        return if (opened) ExternalPlayerOpenResult.Opened else ExternalPlayerOpenResult.Failed
    }

    actual fun buildIntent(
        request: ExternalPlayerPlaybackRequest,
        playerId: String?,
    ): ExternalPlayerIntentResult =
        ExternalPlayerIntentResult.Success(DesktopExternalPlayerIntent(request, playerId))

    internal fun launch(intent: Any): Boolean {
        val desktopIntent = intent as? DesktopExternalPlayerIntent ?: return false
        return open(desktopIntent.request, desktopIntent.playerId) == ExternalPlayerOpenResult.Opened
    }

    private fun openUri(rawUri: String): Boolean {
        val uri = runCatching { URI(rawUri) }.getOrNull() ?: return false
        val desktop = runCatching { Desktop.getDesktop() }.getOrNull()

        if (desktop != null && Desktop.isDesktopSupported()) {
            val opened = runCatching {
                if (uri.scheme.equals("file", ignoreCase = true)) {
                    desktop.open(File(uri))
                } else {
                    desktop.browse(uri)
                }
            }.isSuccess
            if (opened) return true
        }

        return openWithPlatformCommand(rawUri)
    }

    private fun openWithPlatformCommand(rawUri: String): Boolean {
        val osName = System.getProperty("os.name").orEmpty().lowercase()
        val command = when {
            osName.contains("mac") -> listOf("open", rawUri)
            osName.contains("win") -> listOf("rundll32", "url.dll,FileProtocolHandler", rawUri)
            else -> listOf("xdg-open", rawUri)
        }
        return runCatching { ProcessBuilder(command).start() }.isSuccess
    }
}

private val safePlayerUrl = Regex("^(https?|file)://\\S+$", RegexOption.IGNORE_CASE)

/**
 * Builds the argument list for launching [playerId] at [executable]. Returns null when the
 * request carries a URL that could be parsed as a player option (addon URLs are untrusted).
 */
internal fun buildDesktopExternalPlayerCommand(
    playerId: String,
    executable: String,
    request: ExternalPlayerPlaybackRequest,
): List<String>? {
    val source = request.sourceUrl.trim()
    if (!safePlayerUrl.matches(source)) return null
    val subtitles = request.subtitles.orEmpty().map { it.url.trim() }.filter(safePlayerUrl::matches)
    val headers = request.sourceHeaders
        .mapKeys { it.key.filterNot { char -> char == '\r' || char == '\n' || char == ':' }.trim() }
        .mapValues { it.value.filterNot { char -> char == '\r' || char == '\n' }.trim() }
        .filter { it.key.isNotEmpty() }
    val userAgent = headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value
    val referrer = headers.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.value
    val otherHeaders = headers.filterKeys { !it.equals("User-Agent", true) && !it.equals("Referer", true) }
    val title = request.buildPlayerTitle(includeEpisodeTitle = true).replace('\n', ' ')
    val startSeconds = request.resumePositionMs.coerceAtLeast(0L) / 1000L

    // mpv list options split on ',' (user agents contain commas), so each value gets its own flag.
    fun mpvOptions(prefix: String): List<String> = buildList {
        add("${prefix}force-media-title=$title")
        if (startSeconds > 0L) add("${prefix}start=$startSeconds")
        userAgent?.let { add("${prefix}user-agent=$it") }
        referrer?.let { add("${prefix}referrer=$it") }
        otherHeaders.forEach { (name, value) -> add("${prefix}http-header-fields-append=$name: $value") }
        subtitles.forEach { add("${prefix}sub-file=$it") }
    }

    return when (playerId) {
        "iina" -> listOf(executable, "--no-stdin") + mpvOptions("--mpv-") + source
        "mpv" -> listOf(executable) + mpvOptions("--") + source
        "vlc" -> buildList {
            add(executable)
            add("--meta-title=$title")
            if (startSeconds > 0L) add("--start-time=$startSeconds")
            userAgent?.let { add("--http-user-agent=$it") }
            referrer?.let { add("--http-referrer=$it") }
            subtitles.firstOrNull()?.let { add("--sub-file=$it") }
            add(source)
        }
        "infuse" -> listOf("/usr/bin/open", buildDesktopInfuseUrl(source, title, startSeconds, subtitles))
        else -> null
    }
}

private fun buildDesktopInfuseUrl(source: String, title: String, startSeconds: Long, subtitles: List<String>): String =
    buildString {
        append("infuse://x-callback-url/play?url=")
        append(source.encodeURLParameter())
        append("&position=$startSeconds")
        append("&filename=")
        append(title.encodeURLParameter())
        subtitles.forEach { subtitle ->
            append("&sub=")
            append(subtitle.encodeURLParameter())
        }
    }
