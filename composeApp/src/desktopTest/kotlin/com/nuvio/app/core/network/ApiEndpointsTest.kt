package com.nuvio.app.core.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ApiEndpointsTest {
    @Test
    fun urlKeepsTheDefaultsTrailingSlashForm() {
        // AniSkip's default ends in "/", Jikan's does not; call sites append paths accordingly.
        assertEquals("https://mirror.example/v2/", ApiEndpoints.normalize(ApiEndpoint.AniSkip, "https://mirror.example/v2"))
        assertEquals("https://jikan.example/v4", ApiEndpoints.normalize(ApiEndpoint.Jikan, "https://jikan.example/v4/"))
    }

    @Test
    fun rejectsNonHttpUrlsAndSpaces() {
        assertNull(ApiEndpoints.normalize(ApiEndpoint.Jikan, "file:///etc/passwd"))
        assertNull(ApiEndpoints.normalize(ApiEndpoint.Jikan, "api.jikan.moe"))
        assertNull(ApiEndpoints.normalize(ApiEndpoint.TraktClientId, "abc def"))
    }

    @Test
    fun repoMustBeOwnerSlashName() {
        assertEquals("me/my-fork", ApiEndpoints.normalize(ApiEndpoint.UpdateRepo, "/me/my-fork/"))
        assertNull(ApiEndpoints.normalize(ApiEndpoint.UpdateRepo, "https://github.com/me/my-fork"))
    }

    @Test
    fun overrideWinsAndResetRestoresDefault() {
        val saved = mutableMapOf<String, String?>()
        ApiEndpoints.initialize(load = { null }, save = { k, v -> saved[k] = v })
        assertNull(ApiEndpoints.set(ApiEndpoint.Seekr, "https://seekr.example"))
        assertEquals("https://seekr.example", ApiEndpoint.Seekr.value)
        ApiEndpoints.reset(ApiEndpoint.Seekr)
        assertEquals("https://api.seekr.tv", ApiEndpoint.Seekr.value)
        assertNull(saved["overrides"])
    }
}
