package local.mediahub.tv.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Weekend
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.mediahub.tv.core.ProfileDto
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

data class TabSpec(val id: String, val label: String, val icon: ImageVector)

val MainTabs = listOf(
    TabSpec("home", "Home", Icons.Rounded.Home),
    TabSpec("search", "Search", Icons.Rounded.Search),
    TabSpec("browse", "Browse", Icons.Rounded.Tv),
    TabSpec("list", "My List", Icons.AutoMirrored.Rounded.List),
    TabSpec("downloads", "Downloads", Icons.Rounded.Download),
    TabSpec("party", "Party", Icons.Rounded.Weekend)
)

@Composable
fun TopBar(
    activeTab: String,
    profile: ProfileDto?,
    tabFocuses: List<FocusRequester>,
    profileFocus: FocusRequester,
    onTabSelected: (String) -> Unit,
    onProfileClick: () -> Unit,
    onNavigateDown: () -> Unit = {},
    onExit: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Compose's geometric search finds nothing below the ends of this bar — the
    // profile chip sits past a flexible spacer on the right and the logo hugs
    // the left — so Down did nothing and the remote felt stuck on Home. Hand
    // the key to the screen instead and let it focus its content.
    // Note: the bar deliberately has NO row memory. Coming up from the content
    // calls focusActiveTab(), which asks for the pill of the page you are on —
    // and a remembered "last pill used" overrode exactly that, so arriving on
    // the bar selected whatever had been used before instead of the current
    // page. The bar is a shortcut to where you are, not a place with history.

    val downToContent = Modifier.onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
            onNavigateDown()
            true
        } else {
            false
        }
    }

    // The exit control sits at the right end of the bar, past the tabs and
    // before the profile, so leaving is a deliberate detour rather than a
    // neighbour of the tabs the viewer actually uses.
    val exitFocus = remember { FocusRequester() }
    val metrics = currentDesignMetrics("navShellLayout")
    val cScale = metrics.safeChipScale
    val headerScale = metrics.safeHeaderHeightScale
    val dockShape = pillOrCustomShape(metrics.safeCardCornerRadius)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height((TvDimens.TopBarHeight.value * headerScale).dp)
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFF07080C),
                    0.62f to Color(0xFF07080C),
                    1f to Color(0x0007080C)
                )
            )
            .then(downToContent)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = metrics.safeScreenPaddingH.dp)
                .align(Alignment.CenterStart),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy((8f * cScale).dp)
        ) {
            MediaHubBrandMark(
                compact = true,
                modifier = Modifier.padding(end = (10f * cScale).dp)
            )

            // Navigation dock containing all main destinations.
            Row(
                modifier = Modifier
                    .clip(dockShape)
                    .background(MediaHubColors.Surface)
                    .border(1.dp, MediaHubColors.Border, dockShape)
                    .padding(horizontal = (5f * cScale).dp, vertical = (4f * cScale).dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((4f * cScale).dp)
            ) {
                MainTabs.forEachIndexed { index, tab ->
                    TabPill(
                        spec = tab,
                        active = tab.id == activeTab,
                        focusRequester = tabFocuses.getOrNull(index),
                        onClick = { onTabSelected(tab.id) },
                        modifier = Modifier
                            .blockDpadEdges(left = index == 0, up = true)
                            .then(
                                if (index == MainTabs.lastIndex) {
                                    Modifier.onPreviewKeyEvent { event ->
                                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                                            runCatching { exitFocus.requestFocus() }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                } else {
                                    Modifier
                                }
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            ExitPill(
                onClick = onExit,
                focusRequester = exitFocus,
                modifier = Modifier
                    .blockDpadEdges(up = true)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionLeft -> {
                                runCatching { tabFocuses.lastOrNull()?.requestFocus() }
                                true
                            }
                            Key.DirectionRight -> {
                                runCatching { profileFocus.requestFocus() }
                                true
                            }
                            else -> false
                        }
                    }
            )

            ProfileChip(
                profile = profile,
                focusRequester = profileFocus,
                onClick = onProfileClick,
                modifier = Modifier
                    .blockDpadEdges(right = true, up = true)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                            runCatching { exitFocus.requestFocus() }
                            true
                        } else {
                            false
                        }
                    }
            )
        }
    }
}

@Composable
private fun TabPill(
    spec: TabSpec,
    active: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val metrics = currentDesignMetrics("navShellLayout")
    val cScale = metrics.safeChipScale
    val tScale = metrics.safeTextScale
    val shape = pillOrCustomShape(metrics.safeCardCornerRadius)

    // Colour and size move together, quickly, the way Netflix's tabs do: the
    // pill you are on feels physical without ever pulling the bar around.
    val fill by animateColorAsState(
        targetValue = when {
            focused -> MediaHubColors.FocusFill
            active -> Color(0x1FFFFFFF)
            else -> Color.Transparent
        },
        animationSpec = tween(Motion.FastMs),
        label = "tabFill"
    )
    val fg by animateColorAsState(
        targetValue = when {
            focused -> Color(0xFF07080C)
            active -> MediaHubColors.TextPrimary
            else -> MediaHubColors.TextMuted
        },
        animationSpec = tween(Motion.FastMs),
        label = "tabFg"
    )
    val scale = animateFloatAsState(
        targetValue = when {
            pressed -> 0.95f
            focused -> 1.06f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 760f),
        label = "tabScale"
    )

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                shadowElevation = if (focused) 14f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clip(shape)
            .background(fill)
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onPressChanged = { pressed = it },
                onClick = onClick
            )
            .padding(horizontal = (13f * cScale).dp, vertical = (7f * cScale).dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy((6f * cScale).dp)
    ) {
        Icon(
            imageVector = spec.icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size((14f * cScale).dp)
        )
        Text(
            text = spec.label,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = (11f * cScale * tScale).sp,
                lineHeight = (15f * cScale * tScale).sp,
                fontWeight = if (active || focused) FontWeight.Bold else FontWeight.Medium
            )
        )
    }
}

/**
 * Leaving the app is its own control, deliberately set apart from the tabs so
 * Back never has to be an exit key and the only way out is to go to it on
 * purpose.
 */
@Composable
private fun ExitPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null
) {
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val metrics = currentDesignMetrics("navShellLayout")
    val bScale = metrics.safeButtonScale
    val tScale = metrics.safeTextScale
    val shape = pillOrCustomShape(metrics.safeCardCornerRadius)
    val fill by animateColorAsState(
        targetValue = if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface,
        animationSpec = tween(Motion.FastMs),
        label = "exitFill"
    )
    val fg by animateColorAsState(
        targetValue = if (focused) Color(0xFF07080C) else MediaHubColors.TextMuted,
        animationSpec = tween(Motion.FastMs),
        label = "exitFg"
    )
    val scale = animateFloatAsState(
        targetValue = when {
            pressed -> 0.95f
            focused -> 1.06f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 760f),
        label = "exitScale"
    )

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                shadowElevation = if (focused) 14f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clip(shape)
            .background(fill)
            .border(
                1.dp,
                if (focused) MediaHubColors.FocusFill else MediaHubColors.Border,
                shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onPressChanged = { pressed = it },
                onClick = onClick
            )
            .padding(horizontal = (13f * bScale).dp, vertical = (7f * bScale).dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy((6f * bScale).dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.PowerSettingsNew,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size((14f * bScale).dp)
        )
        Text(
            text = "Exit",
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = (11f * bScale * tScale).sp,
                lineHeight = (15f * bScale * tScale).sp,
                fontWeight = FontWeight.Medium
            )
        )
    }
}

@Composable
private fun ProfileChip(
    profile: ProfileDto?,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    val metrics = currentDesignMetrics("navShellLayout")
    val cScale = metrics.safeChipScale
    val tScale = metrics.safeTextScale
    val shape = pillOrCustomShape(metrics.safeCardCornerRadius)
    val fill by animateColorAsState(
        targetValue = if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface,
        animationSpec = tween(Motion.FastMs),
        label = "profileFill"
    )
    val fg by animateColorAsState(
        targetValue = if (focused) Color(0xFF07080C) else MediaHubColors.TextPrimary,
        animationSpec = tween(Motion.FastMs),
        label = "profileFg"
    )
    val scale = animateFloatAsState(
        targetValue = when {
            pressed -> 0.95f
            focused -> 1.06f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 760f),
        label = "profileScale"
    )

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                shadowElevation = if (focused) 14f else 0f
                ambientShadowColor = Color.White
                spotShadowColor = Color.White
                this.shape = shape
            }
            .clip(shape)
            .background(fill)
            .border(
                1.dp,
                if (focused) MediaHubColors.FocusFill else MediaHubColors.Border,
                shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onPressChanged = { pressed = it },
                onClick = onClick
            )
            .padding(
                start = (4f * cScale).dp,
                end = (12f * cScale).dp,
                top = (3f * cScale).dp,
                bottom = (3f * cScale).dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy((7f * cScale).dp)
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .border(1.dp, if (focused) Color(0x4007080C) else Color(0x4DFFFFFF), CircleShape)
        ) {
            AvatarBadge(
                name = profile?.name ?: "?",
                colorHex = profile?.avatarColor ?: "#E50914",
                size = (22f * cScale).toInt().coerceAtLeast(10),
                icon = profile?.avatarIcon
            )
        }
        Text(
            text = profile?.name ?: "Sign in",
            color = fg,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = (11f * cScale * tScale).sp,
                lineHeight = (15f * cScale * tScale).sp,
                fontWeight = FontWeight.SemiBold
            ),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
