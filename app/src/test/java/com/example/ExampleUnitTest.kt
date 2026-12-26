package com.example

import com.example.data.remote.aiWorkerUri
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ExampleUnitTest {
    @Test fun aiCloudOnlyAcceptsTheConfiguredHttpsProxy() {
        assertNotNull(aiWorkerUri("https://nano.example.org/"))
        assertNull(aiWorkerUri("https://generativelanguage.googleapis.com/"))
        assertNull(aiWorkerUri("http://nano.example.org/"))
        assertNull(aiWorkerUri("https://user@nano.example.org/"))
    }
}
