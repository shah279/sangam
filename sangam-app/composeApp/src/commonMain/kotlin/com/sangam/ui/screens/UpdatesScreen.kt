package com.sangam.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.sangam.data.Repository
import com.sangam.model.Run
import com.sangam.ui.*
import com.sangam.ui.components.*
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.*
import kotlinx.datetime.Clock
import kotlin.time.Duration.Companion.hours

/** The longest normal gap between runs is 21:00 to 09:00. */
private val STALE_AFTER = 14.hours
private val INTERRUPTED_AFTER = 2.hours

private fun Run.isStale() = parseInstant(finishedAt)?.let { Clock.System.now() - it > STALE_AFTER } ?: true

/** "Updated 1:08 pm", with a warning colour when collection has stopped. */
@Composable
fun UpdatedLabel(run: Run, onClick: () -> Unit) {
    val c = SangamTheme.colors
    val at = parseInstant(run.finishedAt) ?: return
    Row(
        Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClickLabel = "See update history", onClick = onClick),
        Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
    ) {
        Dot(if (run.isStale()) c.down else c.up, 8.dp)
        Text("Updated ${timeOrDay(at)}", style = MaterialTheme.typography.bodySmall, color = c.muted)
    }
}

private fun outcome(run: Run): String = when (run.status) {
    "success" -> "Completed"
    "partial" -> if (run.error?.contains("caption access blocked") == true) "Completed, YouTube paused captions" else "Completed with problems"
    "running" -> if (parseInstant(run.startedAt)?.let { Clock.System.now() - it > INTERRUPTED_AFTER } == true) "Interrupted" else "Running now"
    else -> "Failed"
}

@Composable
fun UpdatesScreen(nav: Navigator) {
    val c = SangamTheme.colors
    val loader = rememberLoader { Repository.health() }
    Column(Modifier.fillMaxSize()) {
        BackHeader("", nav::back)
        Loaded(loader) { health ->
            val last = health.runs.firstOrNull { it.status != "running" }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = pushedListPadding()) {
                item {
                    Column(Modifier.padding(horizontal = Gutter, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val stale = last?.isStale() ?: true
                        Text(if (stale) "Updates have stopped" else "Up to date", style = MaterialTheme.typography.headlineLarge)
                        val since = parseInstant(last?.finishedAt)?.let(::timeOrDay)
                        Text(
                            if (stale) "Nothing new since ${since ?: "the start"}. Check that Termux is running on the phone that collects data."
                            else "New videos are checked four times a day. Last checked at $since.",
                            style = MaterialTheme.typography.bodyLarge, color = c.muted,
                        )
                        if (health.captionBacklog > 0) Text("${count(health.captionBacklog, "video")} waiting for captions. Every update tries them again.", style = MaterialTheme.typography.bodyMedium)
                        if (health.extractionBacklog > 0) Text("${count(health.extractionBacklog, "video")} waiting to be read.", style = MaterialTheme.typography.bodyMedium)
                        if (health.terminalErrors > 0) Text("${count(health.terminalErrors, "video")} could not be processed.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                item { SectionTitle("Recent updates", Modifier.padding(start = Gutter, end = Gutter, top = 18.dp, bottom = 10.dp)) }
                items(health.runs) { run ->
                    ListRow(null) {
                        Column(Modifier.weight(1f)) {
                            Text(outcome(run), style = MaterialTheme.typography.titleSmall)
                            Text("${count(run.newVideos ?: 0, "new video")}, ${count(run.mentions ?: 0, "mention")}", style = MaterialTheme.typography.bodySmall, color = c.muted)
                        }
                        parseInstant(run.startedAt)?.let { at ->
                            Column(horizontalAlignment = Alignment.End) {
                                Text(relativeDay(run.startedAt), style = MaterialTheme.typography.bodySmall, color = c.muted)
                                Text(clockTime(at), style = MaterialTheme.typography.bodySmall, color = c.muted)
                            }
                        }
                    }
                }
            }
        }
    }
}
