package io.github.inahotech.inahostore

import org.junit.Assert.*
import org.junit.Test

class UpdateRecoveryTest {
    @Test fun firstSyncIsSilentAndOnlyUnseenUninstalledAppsAreAnnounced() {
        val rows = listOf(Listing(app,null,false))
        val ids = availableIds(listOf(app),arrayOf("arm64-v8a"))
        assertTrue(newListings(rows,ids,null).isEmpty())
        assertEquals(rows,newListings(rows,ids,emptySet()))
        assertTrue(newListings(rows,ids,ids).isEmpty())
        assertTrue(newListings(listOf(Listing(app,"1.0",false)),ids,emptySet()).isEmpty())
    }

    @Test fun unpublishedBetaAndIncompatibleAppsWaitForStableCompatibleApk() {
        val entries = listOf(app.copy(releases = emptyList()),
            app.copy(releases = listOf(release.copy(prerelease = true))),
            app.copy(releases = listOf(release.copy(apks = listOf(apk.copy(abi = "x86"))))))
        assertTrue(availableIds(entries,arrayOf("arm64-v8a")).isEmpty())
    }

    private val id = "io.github.inahotech.inahostore"
    private val apk = Apk("store.apk","https://example.com/store.apk","universal",100,"0".repeat(64))
    private val pending = InstallTarget(id,"Inaho Store","1.0.5",apk,true)
    private val release = Release("v1.0.5","1.0.5",false,"","",listOf(apk))
    private val app = Entry(id,"Inaho Store","inaho-tech/inaho-store","",null,emptyList(),
        true,release.tag,null,listOf(release))

    @Test fun replacementWithoutCallbackClearsOnlyCompletedSelfUpdates() {
        assertTrue(pending.completedSelfUpdate(id,"1.0.5"))
        assertTrue(pending.completedSelfUpdate(id,"1.0.6"))
        assertFalse(pending.completedSelfUpdate(id,"1.0.4"))
        assertFalse(pending.completedSelfUpdate(id,"1.0.5-beta.2"))
        assertFalse(pending.completedSelfUpdate(id,null))
        assertFalse(pending.copy(id = "another.app").completedSelfUpdate(id,"1.0.5"))
    }

    @Test fun periodicReminderCanReturnAfterDismissal() {
        val key = updateKey(listOf(Listing(app,"1.0.4",false)))
        assertTrue(shouldNotify(key,null,false))
        assertFalse(shouldNotify(key,key,false))
        assertTrue(shouldNotify(key,key,true))
        assertTrue(shouldNotify(key,"$id@v1.0.4",false))
    }

    @Test fun ignoreMissingAndAlreadyCurrentApps() {
        val rows = listOf(Listing(app,null,false),Listing(app,"1.0.5",false),Listing(app,"1.0.6",false))
        assertFalse(shouldNotify(updateKey(rows),null,true))
    }

    @Test fun notificationsRespectBetaOptIn() {
        val beta = app.copy(releases = listOf(release.copy(prerelease = true)))
        assertEquals("",updateKey(listOf(Listing(beta,"1.0.4",false))))
        assertEquals("$id@v1.0.5",updateKey(listOf(Listing(beta,"1.0.4",true))))
    }
}
