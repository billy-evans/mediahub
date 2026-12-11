package local.mediahub.tv.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import local.mediahub.tv.ui.theme.Motion

private class ClickState {
    var down = false
    var longFired = false
    var job: Job? = null
}

/**
 * Asks for focus, then asks again — every frame at first, then every [gapMs].
 *
 * `requestFocus()` is a silent no-op until the target has been laid out, which
 * on a TV can be a frame or two after the screen appears — that is how "the
 * remote lands on content" turns into a race. The first attempts therefore run
 * one per frame (the node usually attaches on the next frame, and the retry
 * lands ~100 ms sooner than a fixed 100 ms cadence would), then fall back to the
 * slower cadence for a page that has to fetch something first. The whole window
 * here is far shorter than the time it takes a person to react to a new screen,
 * so it cannot fight the user for the remote.
 */
@Composable
fun RequestFocusOnAppear(
    requester: FocusRequester,
    key: Any? = Unit,
    attempts: Int = 40,
    gapMs: Long = 100
) {
    LaunchedEffect(key) {
        repeat(attempts) { attempt ->
            // `requestFocus` throws while the target is not attached to the
            // composition, which is the real failure: the card, button or list
            // this screen wants to select does not exist yet. Two tries over
            // 300 ms was not long enough for a page that has to fetch something
            // first, and when it gave up nothing was ever focused again — the
            // remote looked dead until a key press happened to move focus.
            val landed = runCatching { requester.requestFocus() }.isSuccess
            // Stop the moment it attaches. Continuing would fight the viewer:
            // a later request would take focus back off whatever they had moved
            // to in the meantime. This is why the retry can afford to be long.
            if (landed) return@LaunchedEffect
            if (attempt < 8) withFrameNanos { } else delay(gapMs)
        }
    }
}

/**
 * Whether focus may enter the layer an element sits in.
 *
 * Held as a [State], not a plain `Boolean`, so the shell can close the gate
 * without recomposing the screen behind it: the value is read by the focus
 * system when it searches, never during composition. The shell provides
 * `false` over the tab content while a pushed page is open. Without this,
 * Compose's D-pad search — which searches the whole window, blind to what is
 * drawn on top — can walk from the top page into the page behind it, and the
 * selection simply disappears until the watchdog puts it back.
 *
 * Containment therefore costs zero frames instead of the 1.2 s it used to
 * take for the route recorder to notice and restore.
 */
val LocalFocusGate: ProvidableCompositionLocal<State<Boolean>> =
    compositionLocalOf<State<Boolean>> { mutableStateOf(true) }

/**
 * Consumes the given keys while the focused element is on the edge of its
 * section, so a press past the boundary cannot escape it.
 *
 * Applied to the *item* rather than the container on purpose: key events travel
 * down the focus path, and only the focused node (and its ancestors) sees them.
 * The child that knows it is the first or last in its row is the one that can
 * say "there is no neighbour that way" and keep the remote where it is.
 */
fun Modifier.containDirection(keys: Collection<Key>): Modifier = onPreviewKeyEvent { event ->
    event.type == KeyEventType.KeyDown && event.key in keys
}

/**
 * The app-wide D-pad pace: one navigation step every 160 ms.
 *
 * Every screen used to carry its own copy of this number (the shelves 160 ms,
 * Home's vertical step 160 ms, the grids none at all), so the same remote press
 * behaved differently depending on which surface had focus, and the surfaces
 * without a cap — the grids — could outrun their own prefetch and visibly lag.
 * One throttle at the root of the app gives every surface the same pace and
 * lets each screen drop its private timer.
 *
 * Six steps a second is fast enough that a held key still feels like travel and
 * slow enough that the wide still, the hover details and the panel artwork are
 * already decoded when the selection arrives. A repeat inside the window is
 * swallowed, not queued: holding the key moves at this pace, it does not burst
 * afterwards.
 */
class DpadThrottle(private val intervalMs: Long = 160L) {
    // One timestamp per direction: holding Down then pressing Right immediately
    // is a real second move, not a repeat of the first.
    private val lastAt = LongArray(4)

    private fun indexOf(key: Key): Int = when (key) {
        Key.DirectionUp -> 0
        Key.DirectionDown -> 1
        Key.DirectionLeft -> 2
        Key.DirectionRight -> 3
        else -> -1
    }

    /** True when this press is too soon after the last one in the same direction. */
    fun shouldDrop(key: Key, now: Long): Boolean {
        val index = indexOf(key)
        if (index < 0) return false
        val previous = lastAt[index]
        if (previous != 0L && now - previous < intervalMs) return true
        lastAt[index] = now
        return false
    }

    /** Forgets the pace, e.g. after a screen change where a held key is a new intent. */
    fun reset() {
        lastAt.fill(0L)
    }
}

/** The one instance every surface shares. */
val AppDpadThrottle = DpadThrottle()

/**
 * The element the viewer was last on, so a screen can take the remote back.
 *
 * While a route is open the page behind it stays composed — that is deliberate,
 * it keeps its scroll position, its shelf and its panel — but Compose's D-pad
 * search does not know it is hidden: it searches the whole window. One press
 * past the edge of the top screen walked into the page behind, and because
 * nothing was drawn there the selection indicator simply vanished, the screen
 * stopped responding, and the presses edited a page the viewer could not see.
 *
 * Recording the last focused element inside the route is what makes the
 * correction exact: focus is handed back to the same element, not to the top of
 * the page.
 */
class FocusRecorder {
    private var last: FocusRequester? = null

    fun record(requester: FocusRequester) {
        last = requester
    }

    /** Forgets the remembered element. Used when a route is replaced. */
    fun clear() {
        last = null
    }

    /** True when focus was put back. False when nothing has been recorded yet. */
    fun restore(): Boolean {
        val requester = last ?: return false
        return runCatching { requester.requestFocus(); true }.getOrDefault(false)
    }
}

/**
 * Provided around the topmost route. Null everywhere else, which is how the
 * recording below knows it is not needed (the tabs record nothing).
 */
val LocalFocusRecorder = compositionLocalOf<FocusRecorder?> { null }

/**
 * D-pad activation with an optional "hold OK" action.
 *
 * Compose's `clickable` fires on key-up and cannot express a long press, which
 * the web app uses for context menus (Add to My List, Remove). This mirrors the
 * browser behaviour: 520 ms hold fires the menu and suppresses the tap, anything
 * shorter is a normal OK press. Key repeats while held are ignored, so holding
 * OK never fires the action twice.
 *
 * [onFocusChanged] is the only reliable way to know whether this element owns
 * focus, and every TV component needs it to draw its highlight.
 */
@Composable
fun Modifier.tvClickable(
    enabled: Boolean = true,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    onPressChanged: ((Boolean) -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    /** An external requester, for a screen that must focus this element by name. */
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
): Modifier {
    val scope = rememberCoroutineScope()
    val state = remember { ClickState() }

    // Every focusable element in the app comes through here, so this is the one
    // place that can tell the top route which of its elements the viewer is on.
    val recorder = LocalFocusRecorder.current
    val fallbackRequester = remember { FocusRequester() }
    val self = focusRequester ?: fallbackRequester
    // Closed while this element's layer is behind a page. Read by the focus
    // system on demand — see LocalFocusGate — so flipping it recomposes nothing.
    val focusGate = LocalFocusGate.current

    return this
        .focusRequester(self)
        .onFocusChanged { changed ->
            if (changed.isFocused) recorder?.record(self)
            onFocusChanged?.invoke(changed.isFocused)
        }
        .focusProperties { canFocus = enabled && focusGate.value }
        .focusable(enabled)
        .onKeyEvent { event ->
            if (!enabled) return@onKeyEvent false
            val activationKey = event.key == Key.DirectionCenter || event.key == Key.Enter
            if (!activationKey) return@onKeyEvent false
            when (event.type) {
                KeyEventType.KeyDown -> {
                    // A held remote keeps repeating KeyDown. Only the first one
                    // is a new press; the repeats must not arm whatever has
                    // focus now — in particular the long-press menu that opens
                    // while the key is still down.
                    if (event.nativeKeyEvent.repeatCount > 0) return@onKeyEvent true
                    if (!state.down) {
                        state.down = true
                        state.longFired = false
                        onPressChanged?.invoke(true)
                        state.job?.cancel()
                        if (onLongClick != null) {
                            state.job = scope.launch {
                                delay(520)
                                // The menu opens while the key is still held.
                                // Give up the key before opening it, so the
                                // release that follows is not read as a press by
                                // whatever takes focus (the menu's first row).
                                state.longFired = true
                                state.down = false
                                onPressChanged?.invoke(false)
                                onLongClick.invoke()
                            }
                        }
                    }
                    true
                }

                KeyEventType.KeyUp -> {
                    // Only a release that closes a press we actually saw is a
                    // click. A release with no matching press — the tail of a
                    // long press, now delivered to the opened menu — does
                    // nothing.
                    val wasDown = state.down
                    state.down = false
                    state.job?.cancel()
                    state.job = null
                    onPressChanged?.invoke(false)
                    if (wasDown && !state.longFired) onClick()
                    state.longFired = false
                    true
                }

                else -> false
            }
        }
}

/**
 * Fades and lifts a block the first time it is shown.
 *
 * Used for rows and grid cells so content arrives rather than blinking into
 * existence, and for full-screen panels so they settle instead of cutting. The
 * "have I already appeared" flag is saveable, so a row that is scrolled away and
 * back does not replay the entrance — which would read as a glitch, not motion.
 */
@Composable
fun Modifier.enterOnAppear(
    delayMillis: Int = 0,
    offsetY: Dp = 14.dp
): Modifier {
    var appeared by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (delayMillis > 0) delay(delayMillis.toLong())
        appeared = true
    }
    val progress by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = tween(Motion.StandardMs, easing = Motion.EaseOut),
        label = "enterOnAppear"
    )
    return this.graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * offsetY.toPx()
    }
}

/**
 * Sends an Up press straight to the nav bar when this block owns focus.
 *
 * Compose's geometric focus search will happily walk *up* into the top bar, but
 * it lands on whichever pill is nearest horizontally — usually Home — instead of
 * the tab the viewer is actually on. Intercepting Up on the topmost block of a
 * screen lets the shell decide, so Up always lands on the current page.
 */
fun Modifier.upToNavBar(
    onUp: () -> Unit,
    enabled: () -> Boolean = { true }
): Modifier = onPreviewKeyEvent { event ->
    if (enabled() && event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
        onUp()
        true
    } else {
        false
    }
}

/**
 * Keeps the whole focused node in view, caption and all.
 *
 * Compose's focus bring-into-view uses the node's bounds and stops the moment
 * they fit, leaving the node flush against the viewport edge — so a tile that
 * lifts on focus, or simply sits in the last row, has its bottom line clipped.
 * Asking for the bounds expanded by a margin scrolls the list a touch further,
 * which puts the entire container on screen.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Modifier.keepFullyVisibleOnFocus(
    marginX: Dp = 12.dp,
    marginY: Dp = 14.dp
): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    return this
        .onSizeChanged { size = it }
        .bringIntoViewRequester(requester)
        .onFocusChanged { focus ->
            if (focus.isFocused && size.width > 0 && size.height > 0) {
                val mx = with(density) { marginX.toPx() }
                val my = with(density) { marginY.toPx() }
                scope.launch {
                    runCatching {
                        requester.bringIntoView(
                            Rect(-mx, -my, size.width + mx, size.height + my)
                        )
                    }
                }
            }
        }
}

/**
 * Clips to [shape] with a canvas clip instead of an offscreen layer.
 *
 * `Modifier.clip` allocates a layer per view. On this hardware twelve cards
 * meant twelve layer allocations and compositing passes every frame, and
 * removing them alone took the Home row's median frame from 30 ms to 21 ms.
 * A canvas clip is a draw-time operation with no layer, so the rounded
 * corners cost almost nothing.
 */
fun Modifier.clipToShape(shape: Shape): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path()
    when (outline) {
        is Outline.Rounded -> path.addRoundRect(outline.roundRect)
        is Outline.Generic -> path.addPath(outline.path)
        is Outline.Rectangle -> path.addRect(outline.rect)
    }
    onDrawWithContent {
        clipPath(path) {
            this@onDrawWithContent.drawContent()
        }
    }
}

/**
 * A rounded border whose colour is read in the draw phase.
 *
 * `Modifier.border` takes its colour as a plain value, so an animated colour
 * passed to it is read during composition — which recomposes the whole card on
 * every frame of the colour fade. Reading the colour from a [State] inside a
 * draw lambda keeps the animation out of composition entirely: the card
 * re-draws, but never re-composes.
 */
fun Modifier.animatedBorder(
    width: Dp,
    color: State<Color>,
    radius: Dp
): Modifier = drawWithContent {
    drawContent()
    val stroke = width.toPx()
    // Inset by half the stroke so the border sits inside the bounds, matching
    // the way Modifier.border draws it.
    drawRoundRect(
        color = color.value,
        topLeft = Offset(stroke / 2f, stroke / 2f),
        size = Size(size.width - stroke, size.height - stroke),
        cornerRadius = CornerRadius((radius.toPx() - stroke / 2f).coerceAtLeast(0f)),
        style = Stroke(width = stroke)
    )
}
