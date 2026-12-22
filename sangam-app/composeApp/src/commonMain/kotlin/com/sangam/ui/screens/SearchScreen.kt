package com.sangam.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sangam.data.Repository
import com.sangam.data.buildConsensus
import com.sangam.model.InstrumentName
import com.sangam.ui.*
import com.sangam.ui.components.*
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.shortCompanyName
import com.sangam.util.tickerLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** One search for creators, mentioned stocks and every listed company. */
@Composable
fun SearchScreen(nav: Navigator) {
    var query by rememberSaveable { mutableStateOf("") }
    val term = query.trim()
    val focus = remember { FocusRequester() }
    val loader = rememberLoader { Repository.market() to Repository.channels() }
    var listed by remember { mutableStateOf<List<InstrumentName>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    val c = SangamTheme.colors

    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    LaunchedEffect(term) {
        if (term.length < 2) { listed = emptyList(); searching = false; return@LaunchedEffect }
        searching = true
        delay(250)
        listed = try { Repository.searchInstruments(term) } catch (e: CancellationException) { throw e } catch (e: Throwable) { emptyList() }
        searching = false
    }

    val info = loader.data?.first?.info.orEmpty()
    val consensus = rememberComputed(loader.data) {
        loader.data?.first?.let { m -> buildConsensus(m.mentions.filter { it.instrumentType == "stock" }) }.orEmpty()
    }.orEmpty()
    val mentioned = rememberComputed(term, consensus) {
        if (term.length < 2) emptyList()
        else consensus.filter { it.title(info[it.name]).contains(term, true) || it.name.contains(term, true) || it.rawName.contains(term, true) }
            .sortedByDescending { it.name.equals(term, true) }.take(8)
    }.orEmpty()
    val creators = remember(term, loader.data) {
        if (term.length < 2) emptyList() else loader.data?.second.orEmpty().filter { it.name.contains(term, true) }
    }
    val others = remember(listed, mentioned) { val shown = mentioned.map { it.name }.toSet(); listed.filter { it.symbol !in shown } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 6.dp, end = Gutter, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(nav::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            TextField(
                query, { query = it }, Modifier.weight(1f).focusRequester(focus),
                placeholder = { Text("Company, symbol or creator") },
                trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } },
                singleLine = true, shape = CircleShape,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = c.surface, unfocusedContainerColor = c.surface, cursorColor = c.marigold,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    focusedPlaceholderColor = c.muted, unfocusedPlaceholderColor = c.muted,
                ),
            )
        }
        when {
            term.length < 2 -> Message("Find a stock or creator", "Type a company name, an NSE or BSE symbol, or a creator. You can add any listed stock to your radar from its page.")
            mentioned.isEmpty() && creators.isEmpty() && others.isEmpty() ->
                if (searching || loader.state is Async.Loading) SkeletonList(4)
                else Message("No match for “$term”", "Check the spelling, or try the stock's symbol.")
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = pushedListPadding()) {
                if (creators.isNotEmpty()) {
                    item { Heading("Creators") }
                    items(creators, key = { "c" + it.channelId }) { creator ->
                        ListRow({ nav.push(Screen.CreatorDetail(creator.channelId, creator.name)) }) {
                            Text(creator.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            if (creator.isSebiRegistered == true) SebiTag()
                        }
                    }
                }
                if (mentioned.isNotEmpty()) {
                    item { Heading("Mentioned by creators") }
                    items(mentioned, key = { "m" + it.name }) { StockRow(it, info[it.name]) { nav.push(it.detail()) } }
                }
                if (others.isNotEmpty()) {
                    item { Heading(if (mentioned.isEmpty()) "Listed companies" else "Other listed companies") }
                    items(others, key = { "l" + it.symbol }) { company ->
                        ListRow({ nav.push(Screen.StockDetail(company.symbol, shortCompanyName(company.name))) }) {
                            Text(shortCompanyName(company.name), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(tickerLabel(company.symbol), style = MaterialTheme.typography.bodySmall, color = c.muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) = SectionTitle(text, Modifier.padding(start = Gutter, end = Gutter, top = 18.dp, bottom = 10.dp))
