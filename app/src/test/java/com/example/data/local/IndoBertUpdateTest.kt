package com.example.data.local

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IndoBertUpdateTest {
    @Test fun installationAndRollback() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        var version = ModelUpdate.BUNDLED_VERSION + 1
        var payload = "abc"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val requests = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            requests.add(path)
            val body = if (path.endsWith("manifest.json")) {
                JSONObject().put("format", "catbit-indobert-lite-v1").put("version", version)
                    .put("bytes", 3).put("sha256", digest).toString()
            } else payload
            Response.Builder().request(request).code(200).message("OK")
                .protocol(Protocol.HTTP_1_1).body(body.toResponseBody()).build()
        }.build()
        val manager = ModelDownloadManager(context, client)
        assertEquals(ModelUpdate.BUNDLED_VERSION, (manager.state.value as ModelState.Ready).version)
        assertNull(manager.current())
        assertTrue(requests.isEmpty())
        manager.download { fail() }
        assertTrue(manager.state.value is ModelState.Available)
        assertEquals(1, requests.size)
        manager.download { assertEquals(payload, it.readText()) }
        assertTrue(requests.last().endsWith("indobert-v$version/nanomoney.onnx"))
        val first = requireNotNull(manager.current())
        assertEquals(first, ModelDownloadManager(context, client).current())
        manager.download { fail() }
        assertEquals(version, (manager.state.value as ModelState.Ready).version)
        version++
        for (bad in listOf("abd", "incomplete", "a")) {
            payload = bad
            manager.download { fail() }
            manager.download { fail() }
            assertEquals(first, manager.current())
        }
        payload = "abc"
        manager.download { fail() }
        manager.download { error("Incompatible model") }
        assertEquals(first, manager.current())
        first.writeText("corrupt")
        assertNull(ModelDownloadManager(context, client).current())
        assertFalse(first.exists())
    }
}
