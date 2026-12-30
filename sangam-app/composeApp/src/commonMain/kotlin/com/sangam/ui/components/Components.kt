package com.sangam.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sangam.data.Stance
import com.sangam.data.Votes
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.percent
import kotlinx.coroutines.launch

val Gutter = 20.dp

/** List padding for pushed screens, which have no tab bar to keep them clear of the system bar. */
@Composable
fun pushedListPadding(): PaddingValues =
    PaddingValues(bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())

/** The logo, "Confluence": two rivers meet and rise as one line. */
@Composable
fun SangamMark(size: Dp, modifier: Modifier = Modifier) {
    val c = SangamTheme.colors
    Box(modifier.size(size).drawBehind {
        val u = this.size.width / 100f
        fun curve(vararg p: Float) = Path().apply {
            moveTo(p[0] * u, p[1] * u)
            cubicTo(p[2] * u, p[3] * u, p[4] * u, p[5] * u, p[6] * u, p[7] * u)
        }
        val stroke = Stroke(13f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val gold = if (c.ground.luminance() > 0.5f) Color(0xFFD88A00) else c.marigold
        drawPath(curve(12f, 27f, 38f, 27f, 40f, 58f, 57f, 58f), c.river, style = stroke)
        drawPath(curve(12f, 80f, 34f, 80f, 40f, 58f, 57f, 58f), gold, style = stroke)
        drawPath(curve(57f, 58f, 70f, 58f, 74f, 42f, 88f, 22f), c.ink, style = stroke)
    })
}

@Composable
fun RootHeader(title: String, subtitle: String? = null, mark: Boolean = false, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = Gutter, end = Gutter, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (mark) SangamMark(32.dp)
        Column(Modifier.weight(1f)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = SangamTheme.colors.muted) }
        }
        trailing()
    }
}

@Composable
fun BackHeader(label: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 6.dp, end = Gutter, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
        Text(label, style = MaterialTheme.typography.bodyMedium, color = SangamTheme.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, note: String? = null) {
    Column(modifier) {
        Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = SangamTheme.colors.muted) }
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, modifier.heightIn(min = 52.dp), enabled = enabled, shape = CircleShape) {
        icon?.let { Icon(it, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Looks like a search field, opens the search screen. */
@Composable
fun SearchButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = SangamTheme.colors
    Row(
        modifier.fillMaxWidth().height(48.dp).clip(CircleShape).background(c.surface)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = c.muted)
        Text("Search a stock or creator", color = c.muted, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun Segmented(options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val c = SangamTheme.colors
    Row(modifier.fillMaxWidth().clip(CircleShape).background(c.surface).padding(4.dp).selectableGroup()) {
        options.forEachIndexed { i, label ->
            Box(
                Modifier.weight(1f).height(44.dp).clip(CircleShape)
                    .background(if (i == selected) c.raised else Color.Transparent)
                    .selectable(i == selected, role = Role.Tab) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, maxLines = 1,
                    color = if (i == selected) c.ink else c.muted,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

/** A [Segmented] control over pages you can also swipe between. */
@Composable
fun SwipeTabs(labels: List<String>, modifier: Modifier = Modifier, page: @Composable (Int) -> Unit) {
    val pager = rememberPagerState { labels.size }
    val scope = rememberCoroutineScope()
    Column(modifier) {
        Segmented(labels, pager.targetPage, Modifier.padding(horizontal = Gutter)) { scope.launch { pager.animateScrollToPage(it) } }
        HorizontalPager(pager, Modifier.fillMaxSize(), verticalAlignment = Alignment.Top) { page(it) }
    }
}

/** Two choices above a list, usually the period on the left and the order on the right. */
@Composable
fun PickerRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().padding(horizontal = Gutter - 4.dp), Arrangement.SpaceBetween, content = content)

/** "Last 30 days ⌄": a compact choice that opens a menu. */
@Composable
fun Picker(options: List<String>, selected: Int, description: String, onSelect: (Int) -> Unit) {
    val c = SangamTheme.colors
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.DropdownList, onClickLabel = description) { open = true }.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(options[selected], style = MaterialTheme.typography.bodyMedium, color = c.muted)
            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(20.dp), tint = c.muted)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, label ->
                DropdownMenuItem(
                    text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                    onClick = { open = false; onSelect(i) },
                    trailingIcon = { if (i == selected) Icon(Icons.Rounded.Check, "Selected") },
                )
            }
        }
    }
}

/** Gain or loss, with an arrow so colour is never the only signal. */
@Composable
fun Change(value: Double, style: TextStyle = MaterialTheme.typography.bodyMedium, modifier: Modifier = Modifier) {
    val c = SangamTheme.colors
    val up = value >= 0
    Text(
        "${if (up) "▲" else "▼"} ${percent(value)}",
        modifier.clearAndSetSemantics { contentDescription = "${if (up) "up" else "down"} ${percent(value)}" },
        color = if (up) c.up else c.down, style = style, fontWeight = FontWeight.SemiBold, maxLines = 1,
    )
}

@Composable
fun stanceColor(stance: Stance): Color = with(SangamTheme.colors) {
    when (stance) { Stance.BUY -> marigold; Stance.SELL -> down; Stance.NEUTRAL -> neutral }
}

/** One bead per creator, coloured by what they said. */
@Composable
fun VoteDots(votes: Votes) {
    val beads = List(votes.buy) { Stance.BUY } + List(votes.neutral) { Stance.NEUTRAL } + List(votes.sell) { Stance.SELL }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        beads.take(6).forEach { Dot(stanceColor(it)) }
    }
}

@Composable
fun Dot(color: Color, size: Dp = 10.dp) = Box(Modifier.size(size).background(color, CircleShape))

@Composable
fun ActionTag(label: String, stance: Stance) {
    val c = SangamTheme.colors
    val (bg, fg) = when (stance) {
        Stance.BUY -> c.marigold to c.onMarigold
        Stance.SELL -> c.down to c.ground
        Stance.NEUTRAL -> c.raised to c.ink
    }
    Text(
        label, Modifier.background(bg, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 2.dp),
        color = fg, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1,
    )
}

@Composable
fun SebiTag(modifier: Modifier = Modifier) = Text("SEBI registered", modifier, color = SangamTheme.colors.river, style = MaterialTheme.typography.labelSmall, maxLines = 1)

/** List row: rule on top, whole row tappable. */
@Composable
fun ListRow(onClick: (() -> Unit)?, content: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = Gutter)) {
        HorizontalDivider()
        Row(
            Modifier.fillMaxWidth().padding(vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
fun SkeletonList(rows: Int = 7) {
    val pulse by rememberInfiniteTransition().animateFloat(0.45f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse))
    val color = SangamTheme.colors.surface.copy(alpha = pulse)
    @Composable fun bar(width: Dp, height: Dp) = Box(Modifier.size(width, height).background(color, RoundedCornerShape(6.dp)))
    Column(Modifier.fillMaxWidth().padding(Gutter).clearAndSetSemantics { contentDescription = "Loading" }, verticalArrangement = Arrangement.spacedBy(26.dp)) {
        repeat(rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { bar(150.dp, 16.dp); bar(110.dp, 12.dp) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.End) { bar(76.dp, 16.dp); bar(48.dp, 12.dp) }
            }
        }
    }
}
