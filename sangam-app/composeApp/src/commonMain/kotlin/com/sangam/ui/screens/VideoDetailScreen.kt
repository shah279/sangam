package com.sangam.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sangam.data.Repository
import com.sangam.ui.*
import com.sangam.ui.components.*
import com.sangam.util.relativeDay

@Composable
fun VideoDetailScreen(nav: Navigator, videoId: String, title: String) {
    val uri = LocalUriHandler.current
    val loader = rememberLoader(videoId) {
        val mentions = Repository.mentionsForVideo(videoId)
        Triple(Repository.video(videoId), mentions, Repository.stockInfo(mentions.filter { it.instrumentType == "stock" }.mapNotNull { it.resolvedSymbol }))
    }
    Column(Modifier.fillMaxSize()) {
        val channel = loader.data?.second?.firstNotNullOfOrNull { it.video?.channel?.name }
        BackHeader(listOfNotNull(channel, relativeDay(loader.data?.first?.publishedAt).ifBlank { null }).joinToString(", "), nav::back)
        Loaded(loader) { (video, mentions, info) ->
            LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), pushedListPadding()) {
                item {
                    Column(Modifier.padding(horizontal = Gutter, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(video?.title ?: title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                        video?.url?.let { url -> PrimaryButton("Watch on YouTube", icon = Icons.Rounded.PlayArrow) { uri.openUri(url) } }
                        video?.summary?.takeIf { it.isNotBlank() }?.let {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionTitle("In short")
                                Text(it, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
                item {
                    SectionTitle(if (mentions.isEmpty()) "No stocks mentioned" else "Stocks mentioned", Modifier.padding(start = Gutter, end = Gutter, top = 16.dp, bottom = 10.dp))
                }
                items(mentions) { m ->
                    val symbol = m.resolvedSymbol ?: m.rawMention.orEmpty()
                    val name = if (m.instrumentType == "stock") displayName(info[symbol], m.rawMention ?: symbol) else themeName(symbol)
                    CallRow(m, name, sebi = false, since = null, detail = true) { nav.push(Screen.StockDetail(symbol, m.rawMention ?: symbol)) }
                }
            }
        }
    }
}
