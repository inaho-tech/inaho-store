package io.github.inahotech.inahostore

import org.junit.Assert.*
import org.junit.Test

class CatalogRequestTest {
    @Test fun automaticCheckUsesStableUrl() {
        val request = catalogRequest(manual = false)
        assertEquals(CATALOG_URL,request.url.toString())
        assertNull(request.header("Cache-Control"))
    }

    @Test fun manualChecksUseDifferentKeysWithoutChangingTheCatalogPath() {
        val first = catalogRequest(manual = true)
        val second = catalogRequest(manual = true)
        assertEquals(CATALOG_URL,first.url.newBuilder().query(null).build().toString())
        assertFalse(first.url.queryParameter("refresh").isNullOrEmpty())
        assertNotEquals(first.url,second.url)
        assertTrue(first.cacheControl.noCache)
        assertTrue(first.cacheControl.noStore)
    }
}
