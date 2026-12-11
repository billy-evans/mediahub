package local.mediahub.watchtower.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import local.mediahub.watchtower.domain.AiState
import local.mediahub.watchtower.domain.Fmt
import local.mediahub.watchtower.ui.theme.*

// ---------------------------------------------------------------------------
// Surfaces
// ---------------------------------------------------------------------------

@Composable
fun WatchCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    accent: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(WtSurface)
            .border(1.dp, accent?.copy(alpha = 0.35f) ?: WtBorder, shape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(16.dp),
        content = content
    )
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = WtTextFaint,
            modifier = Modifier.weight(1f)
        )
        action?.invoke()
    }
}

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = WtText)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
        }
        trailing?.invoke()
    }
}

// ---------------------------------------------------------------------------
// Status
// ---------------------------------------------------------------------------

fun aiStateColor(state: AiState): Color = when (state) {
    AiState.WORKING -> WtHealthy
    AiState.WAITING -> WtInfo
    AiState.IDLE -> WtTextMuted
    AiState.STALLED -> WtWarning
    AiState.FAILED -> WtDanger
    AiState.UNKNOWN -> WtTextFaint
}

fun severityColor(severity: String): Color = when (severity.lowercase()) {
    "critical", "error" -> WtDanger
    "warning" -> WtWarning
    "info" -> WtInfo
    "ok", "healthy", "green" -> WtHealthy
    else -> WtTextMuted
}

fun healthColor(state: String): Color = when (state.lowercase()) {
    "green", "healthy", "ok" -> WtHealthy
    "amber", "warning" -> WtWarning
    "red", "critical", "danger" -> WtDanger
    else -> WtTextMuted
}

@Composable
fun StatusPill(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(5.dp))
        } else {
            Box(Modifier.size(7.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

@Composable
fun AiStatusPill(state: AiState, label: String = state.label, onClick: (() -> Unit)? = null) =
    StatusPill(label, aiStateColor(state), onClick = onClick)

/** Slow pulse for live things. Respects reduced motion. */
@Composable
fun PulseDot(color: Color, modifier: Modifier = Modifier, active: Boolean = true, reducedMotion: Boolean = false) {
    val alpha = if (!active || reducedMotion) 1f else {
        val transition = rememberInfiniteTransition(label = "pulse")
        val a by transition.animateFloat(
            initialValue = 1f, targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alpha"
        )
        a
    }
    Box(modifier.size(9.dp).clip(CircleShape).background(color.copy(alpha = alpha)))
}

@Composable
fun LiveIndicator(text: String = "LIVE", reducedMotion: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PulseDot(WtAccent, active = true, reducedMotion = reducedMotion)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = WtAccent)
    }
}

// ---------------------------------------------------------------------------
// Metrics
// ---------------------------------------------------------------------------

@Composable
fun MetricTile(
    label: String,
    value: String,
    sub: String? = null,
    accent: Color = WtText,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    onClick: (() -> Unit)? = null
) {
    WatchCard(modifier = modifier, onClick = onClick) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = WtTextFaint, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (sub != null) {
            Spacer(Modifier.height(2.dp))
            Text(sub, style = MaterialTheme.typography.bodySmall, color = WtTextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (progress != null) {
            Spacer(Modifier.height(8.dp))
            WtProgress(progress, accent)
        }
    }
}

@Composable
fun WtProgress(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Int = 6) {
    val f = fraction.coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(height.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(Color.White.copy(alpha = 0.08f))
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(f)
                .clip(RoundedCornerShape(99.dp))
                .background(color)
        )
    }
}

@Composable
fun HealthRing(state: String, alertCount: Int, reason: String, modifier: Modifier = Modifier) {
    val color = healthColor(state)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(64.dp)) {
                val stroke = 7.dp.toPx()
                drawArc(
                    color = Color.White.copy(alpha = 0.08f),
                    startAngle = -90f, sweepAngle = 360f, useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
                )
                val sweep = if (alertCount == 0) 360f else (360f - (alertCount * 42f)).coerceAtLeast(70f)
                drawArc(
                    color = color,
                    startAngle = -90f, sweepAngle = sweep, useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
                )
            }
            Text("$alertCount", style = MaterialTheme.typography.titleMedium, color = color)
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(
                when (state.lowercase()) {
                    "green" -> "All systems nominal"; "amber" -> "Needs attention"; "red" -> "Action required"
                    else -> Fmt.titleCase(state)
                },
                style = MaterialTheme.typography.titleMedium, color = WtText
            )
            Text(reason.ifBlank { "No alerts" }, style = MaterialTheme.typography.bodySmall, color = WtTextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------------------
// Charts (hand-drawn; no chart library)
// ---------------------------------------------------------------------------

@Composable
fun Sparkline(values: List<Float>, color: Color, modifier: Modifier = Modifier, fill: Boolean = true) {
    Canvas(modifier.fillMaxWidth().height(48.dp)) {
        if (values.size < 2) return@Canvas
        val max = (values.maxOrNull() ?: 1f).coerceAtLeast(0.0001f)
        val min = values.minOrNull() ?: 0f
        val range = (max - min).coerceAtLeast(0.0001f)
        val stepX = size.width / (values.size - 1)
        val pts = values.mapIndexed { i, v ->
            Offset(i * stepX, size.height - ((v - min) / range) * (size.height - 6.dp.toPx()) - 3.dp.toPx())
        }
        if (fill) {
            val path = Path().apply {
                moveTo(0f, size.height)
                pts.forEach { lineTo(it.x, it.y) }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(path, color.copy(alpha = 0.16f))
        }
        for (i in 0 until pts.size - 1) {
            drawLine(color, pts[i], pts[i + 1], strokeWidth = 2.2f, cap = StrokeCap.Round)
        }
    }
}

@Composable
fun MiniBars(values: List<Float>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(48.dp)) {
        if (values.isEmpty()) return@Canvas
        val max = (values.maxOrNull() ?: 1f).coerceAtLeast(0.0001f)
        val gap = 2.dp.toPx()
        val barW = (size.width - gap * (values.size - 1)) / values.size
        values.forEachIndexed { i, v ->
            val h = (v / max) * size.height
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (barW + gap), size.height - h),
                size = androidx.compose.ui.geometry.Size(barW, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
            )
        }
    }
}

@Composable
fun Heatmap(cells: List<Pair<Long, Double>>, modifier: Modifier = Modifier) {
    val max = (cells.maxOfOrNull { it.second } ?: 1.0).coerceAtLeast(0.0001)
    Canvas(modifier.fillMaxWidth().height(72.dp)) {
        if (cells.isEmpty()) return@Canvas
        val cols = 53
        val rows = 7
        val cw = size.width / cols
        val ch = size.height / rows
        cells.takeLast(cols * rows).forEachIndexed { i, (_, v) ->
            val col = i / rows
            val row = i % rows
            val intensity = (v / max).toFloat()
            val color = if (intensity <= 0f) Color.White.copy(alpha = 0.05f)
            else lerpColor(WtSurface, WtAccent, 0.25f + intensity * 0.75f)
            drawRoundRect(
                color = color,
                topLeft = Offset(col * cw, row * ch),
                size = androidx.compose.ui.geometry.Size(cw - 1.5f, ch - 1.5f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5f)
            )
        }
    }
}

fun lerpColor(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = a.alpha + (b.alpha - a.alpha) * t
)

// ---------------------------------------------------------------------------
// State hosts
// ---------------------------------------------------------------------------

@Composable
fun LoadingState(rows: Int = 4, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(16.dp)) {
        repeat(rows) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(WtSurface)
                    .border(1.dp, WtBorder, RoundedCornerShape(20.dp))
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun ComputingCard(title: String, message: String, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "computing")
    val angle by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Restart),
        label = "angle"
    )
    WatchCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(22.dp).drawBehind {
                    drawArc(
                        color = WtAccent, startAngle = angle, sweepAngle = 250f,
                        useCenter = false, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, color = WtText)
                Spacer(Modifier.height(2.dp))
                Text(message, style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
            }
        }
    }
}

@Composable
fun EmptyState(title: String, message: String, actionLabel: String? = null, modifier: Modifier = Modifier, onAction: (() -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Filled.Inbox, null, tint = WtTextFaint, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = WtText)
        Spacer(Modifier.height(4.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = WtTextMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun ErrorState(message: String, diagnosticId: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    val clipboard = LocalClipboardManager.current
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Filled.ErrorOutline, null, tint = WtDanger, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(12.dp))
        Text("Something went wrong", style = MaterialTheme.typography.titleMedium, color = WtText)
        Spacer(Modifier.height(4.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = WtTextMuted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).background(WtElevated).clickable {
                clipboard.setText(AnnotatedString(diagnosticId))
            }.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.ContentCopy, null, tint = WtTextFaint, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(diagnosticId, style = MonoSmall, color = WtTextMuted)
        }
        if (onRetry != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry) { Text("Retry") }
        }
    }
}

@Composable
fun OfflineBanner(ageMs: Long, modifier: Modifier = Modifier, onRetry: () -> Unit) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(WtWarning.copy(alpha = 0.14f))
            .border(1.dp, WtWarning.copy(alpha = 0.4f), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.CloudOff, null, tint = WtWarning, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text("Offline — showing data from ${Fmt.duration(ageMs / 1000)} ago. Writes are disabled.", style = MaterialTheme.typography.bodySmall, color = WtWarning, modifier = Modifier.weight(1f))
        TextButton(onClick = onRetry) { Text("Retry", color = WtWarning) }
    }
}

@Composable
fun EnvBanner(env: String, readOnly: Boolean, online: Boolean, reducedMotion: Boolean = false, modifier: Modifier = Modifier) {
    val isProd = env.equals("production", true)
    val color = if (isProd) WtWarning else WtInfo
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp)).background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(999.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(if (isProd) "PRODUCTION" else "STAGING", style = MaterialTheme.typography.labelSmall, color = color)
        if (isProd && readOnly) {
            Spacer(Modifier.width(6.dp))
            Text("· read-only", style = MaterialTheme.typography.labelSmall, color = color)
        }
        Spacer(Modifier.width(6.dp))
        Text(if (online) "· live" else "· offline", style = MaterialTheme.typography.labelSmall, color = if (online) WtHealthy else WtDanger)
    }
}

// ---------------------------------------------------------------------------
// Confirmation and copy
// ---------------------------------------------------------------------------

@Composable
fun ConfirmDialog(
    title: String,
    impact: String,
    confirmLabel: String = "Confirm",
    typedWord: String? = null,
    destructive: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var typed by remember { mutableStateOf("") }
    val enabled = typedWord == null || typed.equals(typedWord, ignoreCase = false)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(impact, style = MaterialTheme.typography.bodyMedium)
                if (typedWord != null) {
                    Spacer(Modifier.height(12.dp))
                    Text("Type $typedWord to confirm:", style = MaterialTheme.typography.bodySmall, color = WtTextMuted)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = typed, onValueChange = { typed = it }, singleLine = true)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = enabled) {
                Text(confirmLabel, color = if (destructive) WtDanger else WtAccent)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun CopyableId(label: String, value: String, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(WtElevated)
            .clickable { clipboard.setText(AnnotatedString(value)) }.padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = WtTextFaint)
            Text(value, style = MonoSmall, color = WtTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Filled.ContentCopy, null, tint = WtTextFaint, modifier = Modifier.size(16.dp))
    }
}

@Composable
fun InfoRow(label: String, value: String, valueColor: Color = WtText, mono: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = WtTextFaint, modifier = Modifier.width(120.dp))
        Text(
            value,
            style = if (mono) MonoSmall else MaterialTheme.typography.bodyMedium,
            color = valueColor,
            modifier = Modifier.weight(1f)
        )
    }
}

// ---------------------------------------------------------------------------
// Pull to refresh (cooperates with LazyColumn via nested scroll)
// ---------------------------------------------------------------------------

@Composable
fun WtPullToRefresh(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val threshold = with(density) { 64.dp.toPx() }
    var offset by remember { mutableFloatStateOf(0f) }
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0 && offset > 0f) {
                    val delta = available.y.coerceAtLeast(-offset)
                    offset = (offset + delta).coerceAtLeast(0f)
                    return Offset(0f, delta)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0) {
                    offset = (offset + available.y * 0.5f).coerceAtMost(threshold * 1.6f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (offset >= threshold) onRefresh()
                offset = 0f
                return Velocity.Zero
            }
        }
    }
    Box(modifier.fillMaxSize().nestedScroll(connection)) {
        content()
        val show = offset > 4f || refreshing
        if (show) {
            val progress = if (refreshing) 1f else (offset / threshold).coerceIn(0f, 1f)
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(WtElevated),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    progress = { if (refreshing) 0f else progress },
                    modifier = Modifier.size(18.dp),
                    color = WtAccent,
                    strokeWidth = 2.dp
                )
            }
        }
    }
}

/** A labelled key/value list for detail sheets. */
@Composable
fun DetailList(rows: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) { rows.forEach { (k, v) -> InfoRow(k, v) } }
}

/**
 * Adds FLAG_SECURE to the host window while this screen is composed, so the
 * login form, settings, users, pairing codes and secret-bearing screens cannot
 * be captured, screen-recorded or shown in the recent-apps thumbnail. The flag
 * is cleared when the screen leaves composition, so documentation screenshots
 * elsewhere still work.
 *
 * The flag is a window-wide bit, so a simple set/clear races during navigation:
 * the outgoing secure screen's onDispose can clear the flag the incoming secure
 * screen just set. A reference count keeps the flag on while any secure screen
 * is composed.
 */
private object SecureFlag {
    private var holders = 0

    fun acquire(window: android.view.Window) {
        holders += 1
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun release(window: android.view.Window) {
        holders = (holders - 1).coerceAtLeast(0)
        if (holders == 0) window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    }
}

@Composable
fun SecureScreen() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? android.app.Activity)?.window
        if (window != null) SecureFlag.acquire(window)
        onDispose { if (window != null) SecureFlag.release(window) }
    }
}
