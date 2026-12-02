package com.example.retrocompanion.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RedactingLoggingInterceptorTest {
    @Test
    fun `redacts the api key and both username query parameters`() {
        val url =
            "https://retroachievements.org/API/API_GetUserRecentlyPlayedGames.php?z=sample_user&y=sample-fake-key-123&u=sample_user&c=10"
                .toHttpUrl()

        val redacted = RedactingLoggingInterceptor.redact(url)

        assertFalse(redacted.toString().contains("sample-fake-key-123"))
        assertFalse(redacted.toString().contains("sample_user"))
        assertEquals("***REDACTED***", redacted.queryParameter("y"))
        assertEquals("***REDACTED***", redacted.queryParameter("z"))
        assertEquals("***REDACTED***", redacted.queryParameter("u"))
        assertEquals("10", redacted.queryParameter("c"))
    }

    @Test
    fun `redacts only the credential parameters that are present`() {
        val url = "https://retroachievements.org/API/API_GetAchievementOfTheWeek.php?z=sample_user".toHttpUrl()

        val redacted = RedactingLoggingInterceptor.redact(url)

        assertEquals(setOf("z"), redacted.queryParameterNames)
        assertEquals("***REDACTED***", redacted.queryParameter("z"))
    }

    @Test
    fun `leaves a url with no credential parameters unchanged`() {
        val url = "https://retroachievements.org/API/Sample.php?c=10".toHttpUrl()

        val redacted = RedactingLoggingInterceptor.redact(url)

        assertEquals(url, redacted)
    }

    @Test
    fun `logged lines contain neither the api key nor the username`() {
        val logged = mutableListOf<String>()
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(RedactingLoggingInterceptor { logged += it })
                // Answers in place of the network, so nothing is sent.
                .addInterceptor { chain ->
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("".toResponseBody())
                        .build()
                }.build()
        val request =
            Request
                .Builder()
                .url("https://retroachievements.org/API/Sample.php?z=sample_user&y=sample-fake-key-123&u=sample_user")
                .build()

        client.newCall(request).execute().close()

        assertEquals(2, logged.size)
        assertFalse(logged.any { "sample-fake-key-123" in it || "sample_user" in it })
    }
}
