package io.github.inahotech.inahostore

import kotlinx.serialization.Serializable

@Serializable data class Catalog(val schemaVersion: Int, val apps: List<Entry>)
@Serializable data class Entry(
    val applicationId: String, val name: String, val repository: String, val summary: String,
    val iconUrl: String?, val screenshots: List<String>, val allowPrerelease: Boolean,
    val latestStableTag: String?, val latestPrereleaseTag: String?, val releases: List<Release>,
    val features: List<String> = emptyList(), val disclaimer: String = "",
    val shortSummary: String = ""
) {
    fun latest(beta: Boolean): Release? = releases
        .filter { !it.prerelease || (beta && allowPrerelease) }
        .maxWithOrNull { a,b -> compareVersions(a.versionName,b.versionName) }
}
@Serializable data class Release(
    val tag: String, val versionName: String, val prerelease: Boolean,
    val publishedAt: String, val notesMarkdown: String, val apks: List<Apk>
) {
    fun choose(abis: Array<String>) = (abis.toList() + "universal")
        .firstNotNullOfOrNull { abi -> apks.find { it.abi == abi } }
}
@Serializable data class Apk(
    val name: String, val url: String, val abi: String, val sizeBytes: Long, val sha256: String,
    val assetId: Long? = null
)

fun compareVersions(left: String, right: String): Int {
    fun parts(v: String) = v.trim().removePrefix("v").substringBefore('+').split('-', limit = 2)
    val a = parts(left)
    val b = parts(right)
    val x = a[0].split('.')
    val y = b[0].split('.')
    for (i in 0 until maxOf(x.size,y.size)) {
        val diff = (x.getOrNull(i)?.toLongOrNull() ?: 0).compareTo(y.getOrNull(i)?.toLongOrNull() ?: 0)
        if (diff != 0) return diff
    }
    if (a.size == 1 || b.size == 1) return b.size.compareTo(a.size)
    val pre = a[1].split('.')
    val other = b[1].split('.')
    for (i in 0 until minOf(pre.size, other.size)) {
        val n = pre[i].toLongOrNull()
        val m = other[i].toLongOrNull()
        val diff = when {
            n != null && m != null -> n.compareTo(m)
            n != null -> -1
            m != null -> 1
            else -> pre[i].compareTo(other[i])
        }
        if (diff != 0) return diff
    }
    return pre.size.compareTo(other.size)
}

internal data class UpdateSections(
    val inProgress: List<Listing>,
    val updates: List<Listing>,
    val installed: List<Listing>
)

internal fun updateSections(sorted: List<Listing>, activeId: String?): UpdateSections {
    val active = sorted.filter { it.app.applicationId == activeId }
    val others = sorted.filter { it.installed != null && it.app.applicationId != activeId }
    val (updates, installed) = others.partition { it.update }
    return UpdateSections(active.filterNot { it.update }, active.filter { it.update } + updates, installed)
}

data class Listing(val app: Entry, val installed: String?, val beta: Boolean) {
    val latest = app.latest(beta)
    val update = installed != null && latest != null && compareVersions(latest.versionName, installed) > 0
    val action = when {
        update -> "更新"
        installed != null -> "開く"
        latest == null -> "未公開"
        else -> "インストール"
    }
}
