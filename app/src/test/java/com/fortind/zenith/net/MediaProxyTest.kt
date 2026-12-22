package com.fortind.zenith.net

import com.fortind.zenith.auth.FortInstance
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaProxyTest {

    @Test
    fun remoteIconGoesThroughTheInstance() {
        assertEquals(
            "https://${FortInstance.HOST}/proxy/preview.webp?url=https%3A%2F%2Fexample.com%2Ficon.svg%3Fv%3D1%262&preview=1",
            proxiedIconUrl("https://example.com/icon.svg?v=1&2"),
        )
    }

    @Test
    fun insecureRemoteIconIsFetchedByTheInstance() {
        assertEquals(
            "https://${FortInstance.HOST}/proxy/preview.webp?url=http%3A%2F%2Fexample.com%2Ffavicon.ico&preview=1",
            proxiedIconUrl("http://example.com/favicon.ico"),
        )
    }

    @Test
    fun ownFilesAreNotProxied() {
        val own = "https://${FortInstance.HOST}/files/icon.png"
        assertEquals(own, proxiedIconUrl(own))
    }

    @Test
    fun lookalikeHostIsProxied() {
        val url = "https://${FortInstance.HOST}.evil.example/icon.png"
        assertEquals("https://${FortInstance.HOST}/proxy/preview.webp?url=https%3A%2F%2F${FortInstance.HOST}.evil.example%2Ficon.png&preview=1", proxiedIconUrl(url))
    }
}
