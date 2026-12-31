package io.github.inahotech.inahostore

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class UpdateBatchTest {
    private val storeId = "store"
    private val universal = Apk("universal.apk","https://example.com/a","universal",123,"a".repeat(64))
    private val arm = universal.copy(name = "arm.apk",abi = "arm64-v8a")
    private val abis = arrayOf("arm64-v8a")
    private fun row(id: String,installed: String? = "1.0",apks: List<Apk> = listOf(universal),
                    beta: Boolean = false, optIn: Boolean = false): Listing {
        val release = Release("v2","2.0",beta,"","",apks)
        return Listing(Entry(id,id,id,"",null,emptyList(),true,null,null,listOf(release)),installed,optIn)
    }

    @Test fun selectsCompatibleInstalledUpdatesOnceAndStoreLast() {
        val rows = listOf(row(storeId),row("new",null),row("current","2.0"),row("first"),
            row("x86",apks = listOf(arm.copy(abi = "x86"))),row("first"),
            row("second",apks = listOf(universal,arm)),row("stableOnly",beta = true),
            row("beta",beta = true,optIn = true))
        val targets = updateTargets(rows,abis,storeId)
        assertEquals(listOf("first","second","beta",storeId),targets.map { it.id })
        assertEquals(arm,targets[1].apk)
        assertTrue(targets.all { it.update })
    }

    @Test fun approvalAppliesOnlyToExactCurrentArtifact() {
        val targets = updateTargets(listOf(row("one"),row(storeId)),abis,storeId)
        val queue = UpdateBatch(targets)
        assertFalse(queue.authorizes(queue.current))
        val approved = queue.copy(approved = true)
        assertTrue(approved.authorizes(queue.current))
        assertFalse(approved.authorizes(queue.current.copy(apk = arm)))
        assertFalse(approved.authorizes(targets.last()))
        val next = Json.decodeFromString<UpdateBatch>(Json.encodeToString(approved.next()!!))
        assertTrue(next.authorizes(targets.last()))
        assertEquals(1,next.index)
        assertTrue(next.remaining.isEmpty())
        assertNull(next.next())
    }
}
