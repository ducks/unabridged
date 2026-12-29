package dev.getmoist.unabridged.sources

import com.google.gson.JsonParser
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class LibroTest {
    private val server = MockWebServer()
    private val api =
        LibroApi(
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    assertEquals("https", request.url.scheme)
                    assertEquals("libro.fm", request.url.host)
                    val url =
                        server
                            .url(request.url.encodedPath)
                            .newBuilder()
                            .encodedQuery(request.url.encodedQuery)
                            .build()
                    chain.proceed(request.newBuilder().url(url).build())
                }
                .build()
        )

    private class Memory : TokenStore {
        var value: String? = null

        override fun save(token: String) {
            value = token
        }

        override fun clear() {
            value = null
        }

        override fun read() = value
    }

    private val vault = Memory()

    private fun account() = LibroAccount(CoroutineScope(Dispatchers.Unconfined), vault, api)

    private fun success() =
        server.enqueue(MockResponse().setBody("""{"access_token":"test-token"}"""))

    @After fun shutdown() = server.shutdown()

    @Test
    fun loginCheckRestoreAndDisconnect() {
        success()
        val first = account()
        first.login(" test@example.invalid ", " a+\"& ")
        val post = server.takeRequest()
        assertEquals("POST", post.method)
        assertEquals("/oauth/token", post.path)
        assertNull(post.getHeader("Authorization"))
        val json = JsonParser.parseString(post.body.readUtf8()).asJsonObject
        assertEquals("password", json["grant_type"].asString)
        assertEquals("test@example.invalid", json["username"].asString)
        assertEquals(" a+\"& ", json["password"].asString)
        assertEquals("test-token", vault.value)
        val restored = account()
        assertTrue(restored.state.value.saved)
        server.enqueue(MockResponse().setBody("""{"audiobooks":[{},{}]}"""))
        restored.checkAccess()
        val check = server.takeRequest()
        assertEquals("/api/v10/library?page=1", check.path)
        assertEquals("Bearer test-token", check.getHeader("Authorization"))
        assertEquals(0L, check.bodySize)
        assertTrue(restored.state.value.message.contains("2"))
        restored.disconnect()
        assertNull(vault.value)
        assertFalse(account().state.value.saved)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun refusedOrMalformedResponsesStayPrivate() {
        for (code in listOf(400, 401, 403, 422, 429, 503, 200)) {
            server.enqueue(MockResponse().setResponseCode(code).setBody("private-response"))
            val account = account()
            account.login("user", "private-password")
            assertNull(vault.value)
            assertFalse(account.state.value.toString().contains("private"))
        }
        assertEquals(7, server.requestCount)
    }

    @Test
    fun noCredentialRedirect() {
        server.enqueue(
            MockResponse().setResponseCode(307).setHeader("Location", server.url("/other"))
        )
        success()
        account().login("user", "secret")
        assertEquals(1, server.requestCount)
        assertNull(vault.value)
    }

    @Test
    fun rejectBadTokens() {
        for (body in
            listOf(
                "{}",
                """{"access_token":42}""",
                """{"access_token":"a b"}""",
                "x".repeat(65537),
            )) {
            server.enqueue(MockResponse().setBody(body))
            account().login("user", "secret")
            assertNull(vault.value)
        }
    }

    @Test
    fun onlyAnExpiredSessionClearsTheSavedToken() {
        vault.value = "synthetic"
        val account = account()
        server.enqueue(MockResponse().setResponseCode(503))
        account.checkAccess()
        assertTrue(account.state.value.saved)
        server.enqueue(MockResponse().setResponseCode(401))
        account.checkAccess()
        assertFalse(account.state.value.saved)
        assertNull(vault.value)
    }
}
