package io.github.inahotech.inahostore

import org.junit.Assert.*
import org.junit.Test

class CatalogRequestTest {
    private val latest = "a".repeat(40)
    private val previous = "b".repeat(40)
    private fun entry(hash: String) = """
        <entry>
          <id>tag:github.com,2008:Grit::Commit/$hash</id>
        </entry>
    """

    @Test fun ordinaryAutomaticCheckUsesOneRequest() {
        val urls = mutableListOf<String>()
        fetchCatalog(false) { urls.add(it.url.toString()); "catalog" }
        assertEquals(listOf(CATALOG_URL),urls)
    }

    @Test fun manualChecksResolveLatestCatalogEvenWhenBranchIsStale() {
        val history = "https://github.com/inaho-tech/inaho-store/commits/main/catalog.json.atom"
        val urls = mutableListOf<String>()
        var head = previous
        fun refresh() = fetchCatalog(true) { request ->
            assertTrue(request.cacheControl.noCache && request.cacheControl.noStore)
            val url = request.url.toString()
            urls.add(url)
            when (url) {
                history -> "<feed>${entry(head)}${entry(previous)}</feed>"
                CATALOG_URL -> "stale"
                CATALOG_URL.replace("/main/","/$head/") -> head
                else -> error(url)
            }
        }
        assertEquals(previous,refresh())
        head = latest
        assertEquals(latest,refresh())
        assertEquals(4,urls.size)
        assertFalse(CATALOG_URL in urls)
    }

    @Test fun invalidHeadNeverFallsThroughToAnOlderEntry() {
        for (hash in listOf("main","../other","",latest + "a")) {
            assertTrue(runCatching { catalogRevision(entry(hash) + entry(previous)) }.isFailure)
        }
    }

    @Test fun immediateRestartAvoidsOldBranchCopy() {
        assertTrue(needsRevision(true,0,500000))
        assertTrue(needsRevision(false,1000,301000))
        assertFalse(needsRevision(false,1000,301001))
        assertFalse(needsRevision(false,0,500000))
    }
}
