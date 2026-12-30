package io.github.inahotech.inahostore

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.*
import androidx.compose.runtime.*
import java.time.Instant

enum class AppOrder(val title: String) {
    NEWEST("更新日 ・ 新しい順"),
    OLDEST("更新日 ・ 古い順"),
    NAME_ASC("アプリ名 ・ 昇順"),
    NAME_DESC("アプリ名 ・ 降順");

    val ascending get() = this == OLDEST || this == NAME_ASC

    fun arrange(rows: List<Listing>): List<Listing> {
        val names = compareBy<Listing,String>(String.CASE_INSENSITIVE_ORDER) { it.app.name }
        val dates = if (this == NEWEST) reverseOrder<Instant>() else naturalOrder<Instant>()
        val comparator = when (this) {
            NAME_ASC -> names
            NAME_DESC -> names.reversed()
            else -> compareBy<Listing,Instant?>(nullsLast(dates)) {
                it.latest?.publishedAt?.let { date -> runCatching { Instant.parse(date) }.getOrNull() }
            }.then(names)
        }
        return rows.sortedWith(comparator.thenBy { it.app.applicationId })
    }

    companion object {
        fun restore(value: String?) = entries.find { it.name == value } ?: NEWEST
    }
}

@Composable
fun SortMenu(order: AppOrder,select: (AppOrder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Jelly(R.raw.j_sort,"並び替え、${order.title}",24,active = order.ascending)
        }
        DropdownMenu(expanded = open,onDismissRequest = { open = false }) {
            AppOrder.entries.forEach { choice ->
                DropdownMenuItem(text = { Text(choice.title) },onClick = {
                    select(choice)
                    open = false
                },trailingIcon = { if (order == choice) Jelly(R.raw.j_check,size = 20) })
            }
        }
    }
}
