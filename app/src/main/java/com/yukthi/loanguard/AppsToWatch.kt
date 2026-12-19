package com.yukthi.loanguard

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

private const val SHORT_LIST = 8

/**
 * One checkbox per app. Nothing is ticked until the user ticks it. [refresh] changes when the screen is
 * shown again, so newly installed or newly notifying apps appear.
 */
@Composable
fun AppsToWatch(refresh: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    val list = remember { WatchedApps.get(context) }
    var watched by remember(refresh) { mutableStateOf(list.watched) }
    var all by remember { mutableStateOf(false) }
    val apps = remember(refresh) {
        list.choices(WatchedApps.suggestions(context)) { WatchedApps.label(context, it) != null }
            .map { it to WatchedApps.label(context, it).orEmpty() }
            .sortedBy { it.second.lowercase() }
    }
    Text(
        stringResource(R.string.watch_body),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (apps.none { it.first in watched }) Text(stringResource(R.string.watch_none), style = MaterialTheme.typography.bodyMedium)
    for ((packageName, label) in if (all) apps else apps.take(SHORT_LIST)) {
        val on = packageName in watched
        fun toggle() {
            list.set(packageName, !on)
            watched = list.watched
            onChanged()
        }
        Row(
            Modifier.fillMaxWidth().clickable { toggle() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = on, onCheckedChange = { toggle() })
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (apps.size > SHORT_LIST) {
        TextButton(onClick = { all = !all }) {
            Text(
                if (all) stringResource(R.string.watch_show_fewer)
                else pluralStringResource(R.plurals.watch_show_all, apps.size, apps.size)
            )
        }
    }
    Text(
        stringResource(R.string.watch_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
