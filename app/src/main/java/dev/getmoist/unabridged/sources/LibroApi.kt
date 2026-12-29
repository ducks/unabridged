package dev.getmoist.unabridged.sources

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

internal class LibroFailure(val detail: String, val expired: Boolean = false) : Exception(detail)

internal class LibroApi(client: OkHttpClient = OkHttpClient()) {
    // Never share credentials with redirects, the browser, or the audio download client.
    private val http =
        client
            .newBuilder()
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()

    private fun request(path: String) =
        Request.Builder()
            .url("https://libro.fm/$path")
            .header("User-Agent", "Unabridged/0.1 (Android)")
            .header("Cache-Control", "no-store")
            .header("Accept", "application/json")

    fun login(email: String, password: String): String {
        val body =
            JsonObject().apply {
                addProperty("grant_type", "password")
                addProperty("username", email.trim())
                addProperty("password", password)
            }
        val request =
            request("oauth/token")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
        val value = execute(request, 65536)["access_token"]
        val token = value?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
        if (token == null || token.length !in 1..16384 || token.any { it.code !in 33..126 })
            throw LibroFailure("Libro.fm returned no usable token. Try the browser library.")
        return token
    }

    fun checkLibrary(token: String): Int {
        val request =
            request("api/v10/library?page=1").header("Authorization", "Bearer $token").build()
        val books = execute(request, 4L * 1024 * 1024)["audiobooks"]
        if (books == null || !books.isJsonArray) throw LibroFailure("Unexpected library format.")
        return books.asJsonArray.size()
    }

    private fun execute(request: Request, limit: Long): JsonObject {
        val checking = request.method == "GET"
        try {
            http.newCall(request).execute().use { response ->
                when (response.code) {
                    200 -> Unit
                    401 ->
                        if (checking) throw LibroFailure("Session expired. Sign in again.", true)
                        else throw LibroFailure("Sign-in declined. Check your email and password.")
                    400,
                    422 -> throw LibroFailure("Libro.fm declined the request. Check your details.")
                    403 -> throw LibroFailure("Libro.fm denied access. Try the browser library.")
                    429 -> throw LibroFailure("Too many requests. Wait before trying again.")
                    else ->
                        throw LibroFailure(
                            "Libro.fm returned HTTP ${response.code}. Try again later."
                        )
                }
                val body = response.body ?: throw LibroFailure("Empty response from Libro.fm.")
                if (body.contentLength() > limit || body.source().request(limit + 1))
                    throw LibroFailure("Unexpectedly large response from Libro.fm.")
                return JsonParser.parseString(body.string()).asJsonObject
            }
        } catch (failure: LibroFailure) {
            throw failure
        } catch (_: IOException) {
            throw LibroFailure("Couldn’t reach Libro.fm. Check your connection and retry.")
        } catch (_: RuntimeException) {
            throw LibroFailure("Unexpected response from Libro.fm. Try the browser library.")
        }
    }
}
