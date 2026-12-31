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

internal fun catalogRequest(manual: Boolean): Request {
    val builder = Request.Builder().url(CATALOG_URL)
    if (manual) {
        // A unique cache key also bypasses shared caches that ignore request headers.
        builder.url("$CATALOG_URL?refresh=${java.util.UUID.randomUUID()}")
            .header("Cache-Control","no-cache, no-store")
    }
    return builder.build()
}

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
                val response = client.newCall(catalogRequest(manual)).execute()
                val raw = response.use {
                    check(it.isSuccessful)
                    it.body.string()
                }
                val fresh = parse(raw)
                val stream = file.startWrite()
                try {
                    stream.write(raw.encodeToByteArray())
                    file.finishWrite(stream)
                } catch (e: Exception) {
                    file.failWrite(stream)
                    throw e
                }
                catalog = fresh
                publish(false)
                true
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                publish(true)
                false
            }
        }
    }
}
