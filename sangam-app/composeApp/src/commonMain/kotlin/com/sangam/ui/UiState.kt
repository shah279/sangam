package com.sangam.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sangam.data.Repository
import com.sangam.ui.components.PrimaryButton
import com.sangam.ui.components.SkeletonList
import com.sangam.ui.theme.SangamTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Async<out T> {
    data object Loading : Async<Nothing>
    data object Failed : Async<Nothing>
    data class Success<T>(val data: T) : Async<T>
}

/** Loads once per key and keeps showing the old data if a refresh fails. */
@Stable
class Loader<T>(private val scope: CoroutineScope, private val load: suspend () -> T) {
    var state by mutableStateOf<Async<T>>(Async.Loading)
        private set
    var refreshing by mutableStateOf(false)
        private set

    val data: T? get() = (state as? Async.Success)?.data

    suspend fun run() {
        try {
            state = Async.Success(load())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            println("Sangam load failed: $e")
            if (state !is Async.Success) state = Async.Failed
        }
    }

    fun refresh() {
        scope.launch {
            refreshing = true
            Repository.clearCache()
            run()
            refreshing = false
        }
    }
}

@Composable
fun <T> rememberLoader(vararg keys: Any?, load: suspend () -> T): Loader<T> {
    val scope = rememberCoroutineScope()
    val loader = remember(*keys) { Loader(scope, load) }
    LaunchedEffect(loader) { loader.run() }
    return loader
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Loaded(loader: Loader<T>, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    PullToRefreshBox(loader.refreshing, onRefresh = loader::refresh, modifier = modifier.fillMaxSize()) {
        when (val state = loader.state) {
            Async.Loading -> {
                var visible by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { delay(150); visible = true }
                if (visible) SkeletonList()
            }
            Async.Failed -> Message(
                "Couldn't load this", "Check your internet connection, then try again.", "Try again", loader::refresh
            )
            is Async.Success -> content(state.data)
        }
    }
}

/** Derives [compute] off the UI thread, keeping the previous result until the new one is ready. */
@Composable
fun <T> rememberComputed(vararg keys: Any?, compute: () -> T): T? {
    val result = remember { mutableStateOf<T?>(null) }
    LaunchedEffect(*keys) { result.value = withContext(Dispatchers.Default) { compute() } }
    return result.value
}

/** Empty and error states that fill the screen: what happened, and what to do next. */
@Composable
fun Message(title: String, body: String, action: String? = null, onAction: () -> Unit = {}) =
    // Scrollable so pull-to-refresh works. That also means it can't go inside a list; use MessageBody there.
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { MessageBody(title, body, action, onAction) }

@Composable
fun MessageBody(title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 64.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyLarge, color = SangamTheme.colors.muted, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(12.dp))
            PrimaryButton(action, onClick = onAction)
        }
    }
}
