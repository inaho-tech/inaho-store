package io.github.inahotech.inahostore

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.util.AtomicFile
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

const val CATALOG_URL = "https://raw.githubusercontent.com/inaho-tech/inaho-store/main/catalog.json"

private const val HISTORY_URL = "https://github.com/inaho-tech/inaho-store/commits/main/catalog.json.atom"
private val revisionPattern = Regex("""<entry>\s*<id>tag:github\.com,2008:Grit::Commit/([0-9a-f]{40})</id>""")

// GitHub's raw CDN can ignore both query strings and Cache-Control on branch URLs.
// Only accept the first entry and construct the raw URL locally, never from a feed link.
internal fun catalogRevision(atom: String): String {
    val first = atom.substringBefore("</entry>")
    return requireNotNull(revisionPattern.find(first)?.groupValues?.get(1)) { "カタログの版を確認できません" }
}

internal fun fetchCatalog(pinned: Boolean, get: (Request) -> String): String {
    if (!pinned) return get(Request.Builder().url(CATALOG_URL).build())
    fun request(url: String) = Request.Builder().url(url)
        .header("Cache-Control","no-cache, no-store, max-age=0").build()
    val revision = catalogRevision(get(request(HISTORY_URL)))
    return get(request(CATALOG_URL.replace("/main/","/$revision/")))
}

// A startup check immediately after a manual refresh must not roll back to
// the branch copy still served during GitHub's five-minute cache window.
internal fun needsRevision(manual: Boolean, lastManual: Long, now: Long): Boolean =
    manual || (lastManual > 0 && now - lastManual in 0L..300_000L)

class Store : Application(), ImageLoaderFactory {
    val repo by lazy { Repository(this) }
    val installs by lazy { Installer(this) }
    override fun newImageLoader() = ImageLoader.Builder(this)
        .components { add(SvgDecoder.Factory()) }.build()
}

data class Snapshot(val rows: List<Listing> = emptyList(), val time: Long = 0, val offline: Boolean = false)

class Repository(private val ctx: Context) {
    val client = OkHttpClient.Builder().followSslRedirects(false).build()
    val prefs = ctx.getSharedPreferences("store", Context.MODE_PRIVATE)
    private val file = AtomicFile(File(ctx.filesDir, "catalog.json"))
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var catalog: Catalog? = null
    private val state = MutableStateFlow(Snapshot())
    val snapshot = state.asStateFlow()

    private fun parse(raw: String) = json.decodeFromString<Catalog>(raw).also { c ->
        require(c.schemaVersion == 1 && c.apps.isNotEmpty())
        require(c.apps.distinctBy { it.applicationId }.size == c.apps.size)
        for (app in c.apps) {
            require(app.repository.matches(Regex("inaho-tech/[A-Za-z0-9_.-]+")))
            for (apk in app.releases.flatMap { it.apks }) {
                require(apk.url.startsWith("https://github.com/${app.repository}/releases/download/"))
                require(apk.sha256.matches(Regex("[0-9a-f]{64}")) && apk.sizeBytes > 0)
            }
        }
    }

    private val bundled by lazy {
        ctx.assets.open("catalog.json").bufferedReader().use { parse(it.readText()) }
    }

    private fun publish(offline: Boolean) {
        val rows = catalog?.apps.orEmpty().map { entry ->
            val id = entry.applicationId
            val installed = try {
                ctx.packageManager.getPackageInfo(id, 0).versionName ?: "0"
            } catch (_: PackageManager.NameNotFoundException) { null }
            // Older cached or published catalogs may predate the detailed descriptions.
            val info = bundled.apps.find { it.applicationId == id }
            val app = entry.copy(
                shortSummary = entry.shortSummary.ifBlank { info?.shortSummary.orEmpty() },
                summary = if (entry.features.isEmpty() && info != null) info.summary else entry.summary,
                features = entry.features.ifEmpty { info?.features.orEmpty() },
                disclaimer = entry.disclaimer.ifBlank { info?.disclaimer.orEmpty() }
            )
            Listing(app, installed, prefs.getBoolean("beta:$id", false))
        }
        state.value = Snapshot(rows, file.baseFile.lastModified(), offline)
    }

    suspend fun scan() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (catalog == null) catalog = runCatching { parse(file.readFully().decodeToString()) }.getOrNull()
                ?: bundled
            publish(state.value.offline)
        }
    }

    suspend fun refresh(manual: Boolean = false) = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                val pinned = needsRevision(manual,prefs.getLong("manualCatalogAt",0L),System.currentTimeMillis())
                val raw = fetchCatalog(pinned) { request ->
                    client.newCall(request).execute().use { response ->
                        check(response.isSuccessful)
                        response.body.string()
                    }
                }
                val fresh = parse(raw)
                // On upgrade, compare with the last successful catalog even if WorkManager runs first.
                val baseline = if (!prefs.contains("knownApps") && prefs.getBoolean("welcome_complete",false)) {
                    val old = catalog ?: runCatching { parse(file.readFully().decodeToString()) }.getOrNull() ?: bundled
                    availableIds(old.apps, android.os.Build.SUPPORTED_ABIS)
                } else null
                val stream = file.startWrite()
                try {
                    stream.write(raw.encodeToByteArray())
                    file.finishWrite(stream)
                } catch (e: Exception) {
                    file.failWrite(stream)
                    throw e
                }
                if (manual) prefs.edit().putLong("manualCatalogAt",System.currentTimeMillis()).apply()
                catalog = fresh
                publish(false)
                UpdateNotice.newApps(ctx, state.value.rows, baseline)
                true
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                publish(true)
                false
            }
        }
    }
}
