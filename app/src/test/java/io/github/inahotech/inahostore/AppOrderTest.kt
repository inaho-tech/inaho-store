package io.github.inahotech.inahostore

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AppOrderTest {
    private val app = Json.decodeFromString<Catalog>(File("../catalog.json").readText()).apps.first()
    private val sample = app.releases.first()
    private fun row(name: String, day: Int): Listing {
        val releases = if (day == 0) emptyList() else listOf(sample.copy(publishedAt = "2026-01-0${day}T00:00:00Z"))
        return Listing(app.copy(name = name,releases = releases),null,false)
    }
    private val apps = listOf(row("beta",3),row("zeta",0),row("Alpha",2),row("Gamma",1))

    @Test fun updatesKeepInstalledAppsInTheirOwnSortedSection() {
        val rows = apps.map {
            val app = it.app.copy(applicationId = it.app.name)
            Listing(app,when (app.name) {
                "Alpha" -> "0.0.0"
                "Gamma" -> null
                else -> sample.versionName
            },false)
        }
        val sections = updateSections(rows,null)
        assertEquals(listOf(rows[2]),sections.updates)
        assertEquals(rows.take(2),sections.installed)
        val installing = updateSections(rows,"Gamma")
        assertEquals(listOf(rows[3]),installing.inProgress)
        assertEquals(sections.installed,installing.installed)
        assertEquals(sections.updates,installing.updates)
    }

    @Test fun activeUpdateIsPinnedOnceAndMovesBackAfterCompletion() {
        val rows = apps.filter { it.latest != null }.map {
            Listing(it.app.copy(applicationId = it.app.name),"0.0.0",false)
        }
        val active = updateSections(rows,"Gamma")
        assertEquals(listOf(rows.last()) + rows.dropLast(1),active.updates)
        assertTrue(active.inProgress.isEmpty() && active.installed.isEmpty())
        val completed = rows.map { it.copy(installed = sample.versionName) }
        val done = updateSections(completed,null)
        assertTrue(done.updates.isEmpty())
        assertEquals(completed,done.installed)
    }

    @Test fun defaultOrderAndRestoration() {
        assertEquals(AppOrder.NEWEST,AppOrder.restore(null))
        assertEquals(AppOrder.NEWEST,AppOrder.restore("obsolete"))
        AppOrder.entries.forEach { assertEquals(it,AppOrder.restore(it.name)) }
    }

    @Test fun dateOrdersKeepUnpublishedLast() {
        assertEquals(listOf("beta","Alpha","Gamma","zeta"),AppOrder.NEWEST.arrange(apps).map { it.app.name })
        assertEquals(listOf("Gamma","Alpha","beta","zeta"),AppOrder.OLDEST.arrange(apps).map { it.app.name })
    }

    @Test fun namesIgnoreCase() {
        val names = listOf("Alpha","beta","Gamma","zeta")
        assertEquals(names,AppOrder.NAME_ASC.arrange(apps).map { it.app.name })
        assertEquals(names.reversed(),AppOrder.NAME_DESC.arrange(apps).map { it.app.name })
    }
}
