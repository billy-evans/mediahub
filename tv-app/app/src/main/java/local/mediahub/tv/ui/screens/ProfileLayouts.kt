package local.mediahub.tv.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import local.mediahub.tv.core.ProfileDto
import local.mediahub.tv.core.TvDesignMetricsDto
import local.mediahub.tv.ui.components.AvatarBadge
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.MediaHubBrandMark
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.rememberTvLazyColumnController
import local.mediahub.tv.ui.components.rememberTvLazyRowController
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvLazyRowItem
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.Motion
import local.mediahub.tv.ui.theme.TvDimens

internal data class ProfileActionItem(
    val label: String,
    val style: TvButtonStyle,
    val onClick: () -> Unit
)

internal data class ProfileSurfaceModel(
    val title: String,
    val subtitle: String,
    val footerHint: String,
    val profiles: List<ProfileDto>,
    val activeId: Int,
    val managing: Boolean,
    val focusTick: Int,
    val actions: List<ProfileActionItem>
)

internal data class ProfileSurfaceCallbacks(
    val onProfileClick: (ProfileDto) -> Unit,
    val onProfileLongClick: ((ProfileDto) -> Unit)? = null
)

@Composable
internal fun ProfileAdaptiveBody(
    layoutId: String,
    model: ProfileSurfaceModel,
    callbacks: ProfileSurfaceCallbacks
) {
    val metrics = LocalTvDesignConfig.current.metricsFor("profilesLayout")
    when (layoutId) {
        "profiles-cinema-row" -> ProfilesCinemaRowLayout(model, metrics, callbacks)
        "profiles-split-list" -> ProfilesSplitListLayout(model, metrics, callbacks)
        "profiles-compact-dock" -> ProfilesCompactDockLayout(model, metrics, callbacks)
    }
}

/* ----------------------------------------------------------- 1. Cinema Row */

@Composable
private fun ProfilesCinemaRowLayout(
    model: ProfileSurfaceModel,
    metrics: TvDesignMetricsDto,
    callbacks: ProfileSurfaceCallbacks
) {
    val activeIndex = remember(model.profiles, model.activeId) {
        model.profiles.indexOfFirst { it.id == model.activeId }.coerceAtLeast(0)
    }
    val rowState = rememberLazyListState()
    val rowController = rememberTvLazyRowController(rowState)
    val firstActionFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    if (model.profiles.isNotEmpty()) {
        RequestFocusOnAppear(
            rowController.requesterFor(activeIndex),
            key = Triple("cinema-row", model.profiles.size, model.focusTick)
        )
    } else if (model.actions.isNotEmpty()) {
        RequestFocusOnAppear(firstActionFocus, key = "cinema-row-actions")
    }

    val padH = metrics.safeScreenPaddingH.dp
    val gap = metrics.safeCardGap.dp
    val cardW = (176f * metrics.safeCardScale).coerceIn(132f, 240f).dp
    val cardH = (224f * metrics.safeCardScale).coerceIn(170f, 300f).dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        MediaHubBrandMark(compact = true)
        Spacer(Modifier.height(14.dp))
        Text(
            text = model.title,
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = model.subtitle,
            color = MediaHubColors.TextMuted,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(26.dp))

        if (model.profiles.isNotEmpty()) {
            LazyRow(
                state = rowState,
                contentPadding = PaddingValues(horizontal = padH),
                horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(model.profiles, key = { idx, p -> "cine-p-${p.id}:$idx" }) { index, profile ->
                    val selected = profile.id == model.activeId
                    var focused by remember { mutableStateOf(false) }
                    val scale by animateFloatAsState(
                        targetValue = if (focused) 1.05f else 1f,
                        animationSpec = spring(dampingRatio = 0.7f, stiffness = 700f),
                        label = "cineProfileScale"
                    )
                    val borderColor by animateColorAsState(
                        targetValue = when {
                            focused -> MediaHubColors.FocusRing
                            selected -> MediaHubColors.Accent
                            else -> MediaHubColors.Border
                        },
                        animationSpec = tween(Motion.FastMs),
                        label = "cineProfileBorder"
                    )
                    val shape = RoundedCornerShape(22.dp)

                    Column(
                        modifier = Modifier
                            .width(cardW)
                            .height(cardH)
                            .tvLazyRowItem(
                                controller = rowController,
                                index = index,
                                totalCount = model.profiles.size,
                                blockUp = true,
                                blockDown = model.actions.isEmpty()
                            )
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown && model.actions.isNotEmpty()) {
                                    runCatching { firstActionFocus.requestFocus() }
                                    true
                                } else false
                            }
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                shadowElevation = if (focused) 20f else 8f
                                ambientShadowColor = if (focused) MediaHubColors.FocusFill else MediaHubColors.Background
                                spotShadowColor = if (focused) MediaHubColors.FocusFill else MediaHubColors.Background
                                this.shape = shape
                            }
                            .clip(shape)
                            .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface)
                            .border(if (focused || selected) 2.dp else 1.dp, borderColor, shape)
                            .tvClickable(
                                focusRequester = rowController.requesterFor(index),
                                onFocusChanged = { focused = it },
                                onLongClick = callbacks.onProfileLongClick?.let { cb -> { cb(profile) } },
                                onClick = { callbacks.onProfileClick(profile) }
                            )
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        AvatarBadge(
                            name = profile.name,
                            colorHex = profile.avatarColor,
                            size = 84,
                            icon = profile.avatarIcon
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = profile.name,
                            color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (profile.accountUsername.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = profile.accountUsername,
                                color = if (focused) MediaHubColors.TextDim else MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        when {
                            model.managing -> ProfileTagBadge("EDIT", focused = focused, accent = true)
                            selected -> ProfileTagBadge("ACTIVE", focused = focused, accent = true)
                            else -> ProfileTagBadge("SWITCH", focused = focused, accent = false)
                        }
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
        }

        if (model.actions.isNotEmpty()) {
            Row(
                modifier = Modifier.onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp && model.profiles.isNotEmpty()) {
                        rowController.focusRemembered(scope, model.profiles.size)
                        true
                    } else false
                },
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                model.actions.forEachIndexed { idx, act ->
                    TvButton(
                        text = act.label,
                        style = act.style,
                        focusRequester = if (idx == 0) firstActionFocus else null,
                        modifier = Modifier.strictRowEdges(idx, model.actions.size, blockDown = true),
                        onClick = act.onClick
                    )
                }
            }
        }

        if (model.footerHint.isNotBlank()) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = model.footerHint,
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/* ----------------------------------------------------------- 2. Split List */

@Composable
private fun ProfilesSplitListLayout(
    model: ProfileSurfaceModel,
    metrics: TvDesignMetricsDto,
    callbacks: ProfileSurfaceCallbacks
) {
    val activeIndex = remember(model.profiles, model.activeId) {
        model.profiles.indexOfFirst { it.id == model.activeId }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState()
    val listController = rememberTvLazyColumnController(listState)
    val actionRequesters = remember(model.actions.size) { List(model.actions.size.coerceAtLeast(1)) { FocusRequester() } }
    val scope = rememberCoroutineScope()

    if (model.profiles.isNotEmpty()) {
        RequestFocusOnAppear(
            listController.requesterFor(activeIndex),
            key = Triple("split-list", model.profiles.size, model.focusTick)
        )
    } else if (model.actions.isNotEmpty()) {
        RequestFocusOnAppear(actionRequesters.first(), key = "split-list-actions")
    }

    val clockLabel = remember {
        SimpleDateFormat("HH:mm · EEE, d MMM", Locale.getDefault()).format(Date())
    }
    val activeName = model.profiles.firstOrNull { it.id == model.activeId }?.name.orEmpty()
    val padH = metrics.safeScreenPaddingH.dp

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 34.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        CinemaPanel(
            cornerRadius = TvDimens.RadiusLarge,
            modifier = Modifier
                .weight(0.44f)
                .fillMaxHeight()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MediaHubBrandMark(compact = false)
                Spacer(Modifier.height(6.dp))
                ProfileTagBadge(clockLabel, focused = false, accent = false)
                Text(
                    text = model.title,
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = model.subtitle,
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyLarge
                )
                if (activeName.isNotBlank()) {
                    ProfileTagBadge("Active: $activeName", focused = false, accent = true)
                }

                Spacer(Modifier.weight(1f))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    model.actions.forEachIndexed { idx, act ->
                        TvButton(
                            text = act.label,
                            style = act.style,
                            focusRequester = actionRequesters.getOrNull(idx),
                            modifier = Modifier
                                .fillMaxWidth()
                                .blockDpadEdges(
                                    left = true,
                                    up = idx == 0,
                                    down = idx == model.actions.lastIndex
                                )
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionRight && model.profiles.isNotEmpty()) {
                                        listController.focusRemembered(scope, fallbackIndex = activeIndex)
                                        true
                                    } else false
                                },
                            onClick = act.onClick
                        )
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(0.56f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(model.profiles, key = { idx, p -> "slist-p-${p.id}:$idx" }) { index, profile ->
                val selected = profile.id == model.activeId
                var focused by remember { mutableStateOf(false) }
                val shape = RoundedCornerShape(TvDimens.RadiusLarge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .blockDpadEdges(
                            right = true,
                            up = index == 0,
                            down = index == model.profiles.lastIndex
                        )
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft && model.actions.isNotEmpty()) {
                                runCatching { actionRequesters[0].requestFocus() }
                                true
                            } else false
                        }
                        .clip(shape)
                        .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Surface)
                        .border(
                            if (focused || selected) 2.dp else 1.dp,
                            when {
                                focused -> MediaHubColors.FocusFill
                                selected -> MediaHubColors.Accent
                                else -> MediaHubColors.Border
                            },
                            shape
                        )
                        .tvClickable(
                            focusRequester = listController.requesterFor(index),
                            onFocusChanged = { now ->
                                focused = now
                                if (now) {
                                    listController.noteFocused(
                                        layoutIndex = index,
                                        isTopItem = index == 0,
                                        isBottomItem = index == model.profiles.lastIndex,
                                        scope = scope
                                    )
                                }
                            },
                            onLongClick = callbacks.onProfileLongClick?.let { cb -> { cb(profile) } },
                            onClick = { callbacks.onProfileClick(profile) }
                        )
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    AvatarBadge(
                        name = profile.name,
                        colorHex = profile.avatarColor,
                        size = 54,
                        icon = profile.avatarIcon
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.name,
                            color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (profile.accountUsername.isNotBlank()) {
                            Text(
                                text = profile.accountUsername,
                                color = if (focused) MediaHubColors.TextDim else MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    when {
                        model.managing -> ProfileTagBadge("EDIT", focused = focused, accent = true)
                        selected -> ProfileTagBadge("ACTIVE", focused = focused, accent = true)
                    }
                }
            }
        }
    }
}

/* ----------------------------------------------------------- 3. Compact Dock */

@Composable
private fun ProfilesCompactDockLayout(
    model: ProfileSurfaceModel,
    metrics: TvDesignMetricsDto,
    callbacks: ProfileSurfaceCallbacks
) {
    val activeIndex = remember(model.profiles, model.activeId) {
        model.profiles.indexOfFirst { it.id == model.activeId }.coerceAtLeast(0)
    }
    val rowState = rememberLazyListState()
    val rowController = rememberTvLazyRowController(rowState)
    val firstActionFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    if (model.profiles.isNotEmpty()) {
        RequestFocusOnAppear(
            rowController.requesterFor(activeIndex),
            key = Triple("compact-dock", model.profiles.size, model.focusTick)
        )
    } else if (model.actions.isNotEmpty()) {
        RequestFocusOnAppear(firstActionFocus, key = "compact-dock-actions")
    }

    val padH = metrics.safeScreenPaddingH.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 36.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = padH),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MediaHubBrandMark(compact = true)
            Spacer(Modifier.height(6.dp))
            Text(
                text = model.title,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Black),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = model.subtitle,
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        CinemaPanel(
            cornerRadius = 28.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = padH)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (model.profiles.isNotEmpty()) {
                    LazyRow(
                        state = rowState,
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(model.profiles, key = { idx, p -> "cdock-p-${p.id}:$idx" }) { index, profile ->
                            val selected = profile.id == model.activeId
                            var focused by remember { mutableStateOf(false) }
                            val shape = RoundedCornerShape(TvDimens.RadiusPill)
                            Row(
                                modifier = Modifier
                                    .tvLazyRowItem(
                                        controller = rowController,
                                        index = index,
                                        totalCount = model.profiles.size,
                                        blockUp = true,
                                        blockDown = model.actions.isEmpty()
                                    )
                                    .onPreviewKeyEvent { ev ->
                                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionDown && model.actions.isNotEmpty()) {
                                            runCatching { firstActionFocus.requestFocus() }
                                            true
                                        } else false
                                    }
                                    .clip(shape)
                                    .background(
                                        when {
                                            focused -> MediaHubColors.FocusFill
                                            selected -> MediaHubColors.Accent.copy(alpha = 0.22f)
                                            else -> MediaHubColors.Elevated
                                        }
                                    )
                                    .border(
                                        width = if (focused || selected) 1.5.dp else 1.dp,
                                        color = when {
                                            focused -> MediaHubColors.FocusFill
                                            selected -> MediaHubColors.Accent
                                            else -> MediaHubColors.Border
                                        },
                                        shape = shape
                                    )
                                    .tvClickable(
                                        focusRequester = rowController.requesterFor(index),
                                        onFocusChanged = { focused = it },
                                        onLongClick = callbacks.onProfileLongClick?.let { cb -> { cb(profile) } },
                                        onClick = { callbacks.onProfileClick(profile) }
                                    )
                                    .padding(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AvatarBadge(
                                    name = profile.name,
                                    colorHex = profile.avatarColor,
                                    size = 38,
                                    icon = profile.avatarIcon
                                )
                                Column {
                                    Text(
                                        text = profile.name,
                                        color = if (focused) MediaHubColors.Background else MediaHubColors.TextPrimary,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (selected || model.managing) {
                                        Text(
                                            text = if (model.managing) "Edit" else "Active",
                                            color = if (focused) MediaHubColors.Background else MediaHubColors.Accent,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (model.actions.isNotEmpty()) {
                    Row(
                        modifier = Modifier.onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp && model.profiles.isNotEmpty()) {
                                rowController.focusRemembered(scope, model.profiles.size)
                                true
                            } else false
                        },
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        model.actions.forEachIndexed { idx, act ->
                            TvButton(
                                text = act.label,
                                style = act.style,
                                focusRequester = if (idx == 0) firstActionFocus else null,
                                modifier = Modifier.strictRowEdges(idx, model.actions.size, blockDown = true),
                                onClick = act.onClick
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileTagBadge(text: String, focused: Boolean, accent: Boolean) {
    val shape = RoundedCornerShape(TvDimens.RadiusPill)
    Text(
        text = text,
        color = when {
            focused -> MediaHubColors.TextPrimary
            accent -> MediaHubColors.TextPrimary
            else -> MediaHubColors.TextMuted
        },
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(shape)
            .background(
                when {
                    focused -> MediaHubColors.Background
                    accent -> MediaHubColors.Accent.copy(alpha = 0.24f)
                    else -> MediaHubColors.Elevated
                }
            )
            .border(
                1.dp,
                when {
                    focused -> MediaHubColors.Background
                    accent -> MediaHubColors.Accent.copy(alpha = 0.6f)
                    else -> MediaHubColors.Border
                },
                shape
            )
            .padding(horizontal = 10.dp, vertical = 3.dp)
    )
}
