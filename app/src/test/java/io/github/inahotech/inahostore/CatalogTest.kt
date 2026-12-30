package io.github.inahotech.inahostore

import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.json.Json
import java.io.File

class CatalogTest {
    private val catalog = Json.decodeFromString<Catalog>(File("../catalog.json").readText())
    @Test fun contract() {
        assertTrue(catalog.apps.any { it.applicationId == "io.github.inahotech.inahostore" })
        assertTrue(catalog.apps.all { it.releases.all { r -> r.apks.all { apk -> apk.sha256.length == 64 } } })
    }
    @Test fun semver() {
        assertTrue(compareVersions("v1.10.0","1.9.9") > 0)
        assertTrue(compareVersions("1.2.0-beta.10","1.2.0-beta.2") > 0)
        assertTrue(compareVersions("1.2.0-beta","1.2.0") < 0)
        assertEquals(0,compareVersions("1.2+3","1.2.0"))
    }
    @Test fun abi() {
        val r = catalog.apps.first().releases.first()
        val a = r.apks.first()
        val split = r.copy(apks = listOf(a.copy(abi="universal"),a.copy(abi="x86"),a.copy(abi="arm64-v8a")))
        assertEquals("arm64-v8a",split.choose(arrayOf("arm64-v8a","x86"))?.abi)
        assertEquals("universal",split.choose(arrayOf("armeabi-v7a"))?.abi)
        assertNull(r.copy(apks = listOf(a.copy(abi="x86"))).choose(arrayOf("arm64-v8a")))
    }
    @Test fun channels() {
        val app = catalog.apps.first()
        val stable = app.releases.first().copy(versionName="1.0.0",prerelease=false)
        val beta = stable.copy(versionName="1.1.0-beta",prerelease=true)
        val sample = app.copy(releases=listOf(beta,stable),allowPrerelease=true)
        assertEquals("開く",Listing(sample,"1.0.0",false).action)
        assertEquals("更新",Listing(sample,"1.0.0",true).action)
        assertEquals("インストール",Listing(sample,null,true).action)
        assertEquals(stable,sample.copy(allowPrerelease=false).latest(true))
    }
}
