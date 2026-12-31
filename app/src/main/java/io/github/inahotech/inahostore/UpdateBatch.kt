package io.github.inahotech.inahostore

import kotlinx.serialization.Serializable

@Serializable
data class UpdateBatch(
    val targets: List<InstallTarget>,
    val index: Int = 0,
    val approved: Boolean = false
) {
    val current get() = targets[index]
    val remaining get() = targets.drop(index + 1)

    fun next(): UpdateBatch? = if (index == targets.lastIndex) null else copy(index = index + 1)
    fun authorizes(target: InstallTarget) = approved && current == target
}

internal fun updateTargets(rows: List<Listing>, abis: Array<String>, storeId: String): List<InstallTarget> =
    rows.filter { it.update }.mapNotNull { row ->
        val release = row.latest ?: return@mapNotNull null
        val apk = release.choose(abis) ?: return@mapNotNull null
        InstallTarget(row.app.applicationId,row.app.name,release.versionName,apk,true)
    }.distinctBy { it.id }.sortedBy { it.id == storeId }
