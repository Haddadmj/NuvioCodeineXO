package com.nuvio.app.core.network

import com.nuvio.app.features.debrid.PremiumizeConfig
import com.nuvio.app.features.details.ImdbEpisodeRatingsConfig
import com.nuvio.app.features.discordrpc.DiscordConfig
import com.nuvio.app.features.mdblist.MdbListConfig
import com.nuvio.app.features.player.skip.IntroDbConfig
import com.nuvio.app.features.simkl.SimklConfig
import com.nuvio.app.features.trakt.TraktConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

enum class ApiEndpointKind { Url, Id, Secret, Repo }

enum class ApiEndpointGroup(val title: String) {
    Anime("Anime"),
    Playback("Playback"),
    Metadata("Metadata & ratings"),
    Accounts("Account app credentials"),
    App("App"),
}

// shortcut: titles are plain English, not string resources; move to strings.xml if this build gets translated.
enum class ApiEndpoint(
    val id: String,
    val title: String,
    val description: String,
    val group: ApiEndpointGroup,
    val kind: ApiEndpointKind,
    val requiresRestart: Boolean = false,
    private val defaultProvider: () -> String,
) {
    Jikan("jikan", "Jikan (MyAnimeList)", "Anime filler lookups", ApiEndpointGroup.Anime, ApiEndpointKind.Url,
        defaultProvider = { "https://api.jikan.moe/v4" }),
    AnimeFillerList("animefillerlist", "AnimeFillerList", "Filler / mixed-canon episode lists", ApiEndpointGroup.Anime, ApiEndpointKind.Url,
        defaultProvider = { "https://www.animefillerlist.com" }),
    AniSkip("aniskip", "AniSkip", "Anime opening / ending skip times", ApiEndpointGroup.Anime, ApiEndpointKind.Url,
        defaultProvider = { "https://api.aniskip.com/v2/" }),
    AnimeSkip("animeskip", "Anime-Skip", "Anime skip times (GraphQL)", ApiEndpointGroup.Anime, ApiEndpointKind.Url,
        defaultProvider = { "https://api.anime-skip.com/" }),

    IntroDb("introdb", "IntroDB", "Intro / recap / credits skip times", ApiEndpointGroup.Playback, ApiEndpointKind.Url,
        defaultProvider = { IntroDbConfig.URL }),
    Seekr("seekr", "Seekr", "Seek-bar preview thumbnails", ApiEndpointGroup.Playback, ApiEndpointKind.Url,
        defaultProvider = { "https://api.seekr.tv" }),
    ParentalGuide("parental_guide", "Parental guide", "Parental guide shown in the player", ApiEndpointGroup.Playback, ApiEndpointKind.Url,
        defaultProvider = { "https://api.tiffara.com" }),
    OpenSubtitles("opensubtitles", "OpenSubtitles (Stremio)", "Fallback subtitles for audio sync", ApiEndpointGroup.Playback, ApiEndpointKind.Url,
        defaultProvider = { "https://opensubtitles-v3.strem.io" }),

    Tmdb("tmdb", "TMDB API", "Movie and show metadata", ApiEndpointGroup.Metadata, ApiEndpointKind.Url,
        defaultProvider = { "https://api.themoviedb.org/3/" }),
    MdbList("mdblist", "MDBList API", "Ratings from MDBList", ApiEndpointGroup.Metadata, ApiEndpointKind.Url,
        requiresRestart = true, defaultProvider = { "https://api.mdblist.com" }),
    ImdbRatings("imdb_ratings", "IMDb episode ratings", "Per-episode IMDb ratings (SeriesGraph)", ApiEndpointGroup.Metadata, ApiEndpointKind.Url,
        defaultProvider = { ImdbEpisodeRatingsConfig.IMDB_RATINGS_API_BASE_URL }),
    ImdbTapframe("imdb_tapframe", "IMDb ratings fallback", "Fallback IMDb ratings server", ApiEndpointGroup.Metadata, ApiEndpointKind.Url,
        defaultProvider = { ImdbEpisodeRatingsConfig.IMDB_TAPFRAME_API_BASE_URL }),
    ImageProxy("image_proxy", "Image proxy", "Resizes Simkl artwork (wsrv.nl)", ApiEndpointGroup.Metadata, ApiEndpointKind.Url,
        defaultProvider = { "https://wsrv.nl/" }),

    TraktClientId("trakt_client_id", "Trakt client ID", "From your app at trakt.tv/oauth/applications", ApiEndpointGroup.Accounts, ApiEndpointKind.Id,
        defaultProvider = { TraktConfig.CLIENT_ID }),
    TraktClientSecret("trakt_client_secret", "Trakt client secret", "From the same Trakt app", ApiEndpointGroup.Accounts, ApiEndpointKind.Secret,
        defaultProvider = { TraktConfig.CLIENT_SECRET }),
    SimklClientId("simkl_client_id", "Simkl client ID", "From your app at simkl.com/settings/developer", ApiEndpointGroup.Accounts, ApiEndpointKind.Id,
        defaultProvider = { SimklConfig.CLIENT_ID }),
    MdbListClientId("mdblist_client_id", "MDBList client ID", "MDBList account sign-in", ApiEndpointGroup.Accounts, ApiEndpointKind.Id,
        requiresRestart = true, defaultProvider = { MdbListConfig.CLIENT_ID }),
    PremiumizeClientId("premiumize_client_id", "Premiumize client ID", "Premiumize device sign-in", ApiEndpointGroup.Accounts, ApiEndpointKind.Id,
        defaultProvider = { PremiumizeConfig.CLIENT_ID }),
    DiscordClientId("discord_client_id", "Discord application ID", "Discord Rich Presence", ApiEndpointGroup.Accounts, ApiEndpointKind.Id,
        requiresRestart = true, defaultProvider = { DiscordConfig.CLIENT_ID }),

    UpdateRepo("update_repo", "Update source", "GitHub owner/repo checked for updates; empty turns updates off", ApiEndpointGroup.App, ApiEndpointKind.Repo,
        defaultProvider = { "" }),
    ;

    val defaultValue: String get() = defaultProvider()

    /** The value in effect: the user's override, else the built-in default. */
    val value: String get() = ApiEndpoints.get(this)
}

object ApiEndpoints {
    private const val STORE_KEY = "overrides"
    private val json = Json { ignoreUnknownKeys = true }
    private val mutableOverrides = MutableStateFlow<Map<String, String>>(emptyMap())
    val overrides: StateFlow<Map<String, String>> = mutableOverrides.asStateFlow()
    private var persist: (String, String?) -> Unit = { _, _ -> }

    fun initialize(load: (String) -> String?, save: (String, String?) -> Unit) {
        mutableOverrides.value = load(STORE_KEY)
            ?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }
            .orEmpty()
        persist = save
    }

    fun get(endpoint: ApiEndpoint): String =
        mutableOverrides.value[endpoint.id]?.takeIf { it.isNotBlank() } ?: endpoint.defaultValue

    fun isOverridden(endpoint: ApiEndpoint): Boolean = mutableOverrides.value.containsKey(endpoint.id)

    /** Returns an error message, or null when the value was saved. Blank or default resets. */
    fun set(endpoint: ApiEndpoint, raw: String): String? {
        val normalized = normalize(endpoint, raw.trim()) ?: return invalidMessage(endpoint)
        update { current ->
            if (normalized.isEmpty() || normalized == endpoint.defaultValue) current - endpoint.id
            else current + (endpoint.id to normalized)
        }
        return null
    }

    fun reset(endpoint: ApiEndpoint) = update { it - endpoint.id }

    fun resetAll() = update { emptyMap() }

    private fun update(transform: (Map<String, String>) -> Map<String, String>) {
        val next = transform(mutableOverrides.value)
        mutableOverrides.value = next
        persist(STORE_KEY, next.takeIf { it.isNotEmpty() }?.let { json.encodeToString(it) })
    }

    internal fun normalize(endpoint: ApiEndpoint, value: String): String? {
        if (value.isEmpty()) return ""
        if (value.any { it.isWhitespace() }) return null
        return when (endpoint.kind) {
            ApiEndpointKind.Url -> {
                if (!value.startsWith("https://", ignoreCase = true) && !value.startsWith("http://", ignoreCase = true)) return null
                if (runCatching { io.ktor.http.Url(value).host }.getOrNull().isNullOrBlank()) return null
                // Keep the trailing-slash form of the default, since call sites append paths to it.
                if (endpoint.defaultValue.endsWith("/")) value.trimEnd('/') + "/" else value.trimEnd('/')
            }
            ApiEndpointKind.Repo -> value.trim('/').takeIf { Regex("^[A-Za-z0-9-]+/[A-Za-z0-9._-]+$").matches(it) }
            ApiEndpointKind.Id, ApiEndpointKind.Secret -> value
        }
    }

    private fun invalidMessage(endpoint: ApiEndpoint): String = when (endpoint.kind) {
        ApiEndpointKind.Url -> "Enter a full http(s):// address"
        ApiEndpointKind.Repo -> "Enter it as owner/repo"
        ApiEndpointKind.Id, ApiEndpointKind.Secret -> "Remove spaces"
    }
}
