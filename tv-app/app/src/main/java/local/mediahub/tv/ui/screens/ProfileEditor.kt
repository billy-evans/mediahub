package local.mediahub.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.core.ProfileDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.components.AvatarBadge
import local.mediahub.tv.ui.components.ProfileColors
import local.mediahub.tv.ui.components.ProfileIcons
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.TvConfirmDialog
import local.mediahub.tv.ui.components.TvDialogShell
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.cinemaPanel
import local.mediahub.tv.ui.components.profileGlyph
import local.mediahub.tv.ui.components.rememberTvVerticalScrollController
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.components.tvClickable
import local.mediahub.tv.ui.components.tvVerticalScrollItem
import local.mediahub.tv.ui.components.tvVerticalScrollViewport
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

/**
 * Create or edit a profile.
 *
 * A profile is just a name, a colour and an icon — the same three fields the
 * web app writes — so the editor stays a single screen with no nesting. The
 * name is typed with the system keyboard (Google TV ships one) and the rest is
 * pure D-pad.
 */
@Composable
fun ProfileEditor(
    vm: AppViewModel,
    profile: ProfileDto?,
    onClose: () -> Unit
) {
    val creating = profile == null
    var name by remember { mutableStateOf(profile?.name.orEmpty()) }
    var icon by remember { mutableStateOf(profile?.avatarIcon ?: "popcorn") }
    var color by remember { mutableStateOf(profile?.avatarColor ?: "#e50914") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val nameFocus = remember { FocusRequester() }
    val firstIconFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val scrollController = rememberTvVerticalScrollController(scrollState)

    val icons = vm.profiles?.icons?.takeIf { it.isNotEmpty() } ?: ProfileIcons

    RequestFocusOnAppear(nameFocus)

    fun save() {
        if (busy) return
        val clean = name.trim()
        if (clean.isEmpty()) {
            error = "Give the profile a name."
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                if (creating) {
                    vm.hub.createProfile(clean, color, icon)
                } else {
                    vm.hub.updateProfile(profile!!.copy(name = clean, avatarColor = color, avatarIcon = icon))
                }
                vm.refreshProfiles()
                onClose()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Could not save the profile"
            } finally {
                busy = false
            }
        }
    }

    fun remove() {
        val target = profile ?: return
        busy = true
        scope.launch {
            try {
                vm.hub.deleteProfile(target.id)
                vm.refreshProfiles()
                onClose()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Could not delete the profile"
            } finally {
                busy = false
            }
        }
    }

    TvDialogShell(onDismiss = onClose) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .width(720.dp)
                    .tvVerticalScrollViewport(scrollController)
                    .verticalScroll(scrollState)
                    .cinemaPanel(cornerRadius = TvDimens.RadiusLarge, shadow = 24f)
                    .padding(horizontal = 34.dp, vertical = 28.dp)
            ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AvatarBadge(name = name.ifBlank { "?" }, colorHex = color, size = 64, icon = icon)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        text = if (creating) "New profile" else "Edit profile",
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = if (creating) "Pick a name, a colour and an icon."
                        else "Changes apply everywhere this profile is used.",
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 24) name = it },
                label = { Text("Profile name") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MediaHubColors.TextPrimary,
                    unfocusedTextColor = MediaHubColors.TextPrimary,
                    focusedBorderColor = MediaHubColors.TextPrimary,
                    unfocusedBorderColor = MediaHubColors.Border,
                    focusedLabelColor = MediaHubColors.TextMuted,
                    unfocusedLabelColor = MediaHubColors.TextDim,
                    cursorColor = MediaHubColors.Accent,
                    focusedContainerColor = MediaHubColors.Elevated,
                    unfocusedContainerColor = MediaHubColors.Elevated
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier
                    .width(420.dp)
                    .tvVerticalScrollItem(scrollController, isTopItem = true)
                    .focusRequester(nameFocus)
                    .blockDpadEdges(up = true)
                    .onPreviewKeyEvent { event ->
                        // The field would swallow Down for its caret; on a TV it
                        // must step through the form instead.
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                            runCatching { firstIconFocus.requestFocus() }
                            true
                        } else {
                            false
                        }
                    }
            )

            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = error.orEmpty(),
                    color = Color(0xFFFECACA),
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = "ICON",
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
            )
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                icons.chunked(8).forEachIndexed { rowIdx, rowIcons ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowIcons.forEachIndexed { colIdx, key ->
                            IconChoice(
                                icon = key,
                                color = color,
                                selected = key == icon,
                                focusRequester = if (rowIdx == 0 && colIdx == 0) firstIconFocus else null,
                                modifier = Modifier
                                    .tvVerticalScrollItem(scrollController)
                                    .strictRowEdges(colIdx, rowIcons.size),
                                onClick = { icon = key }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                text = "COLOUR",
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProfileColors.forEachIndexed { idx, hex ->
                    ColorChoice(
                        hex = hex,
                        selected = hex == color,
                        modifier = Modifier
                            .tvVerticalScrollItem(scrollController)
                            .strictRowEdges(idx, ProfileColors.size),
                        onClick = { color = hex }
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            val btnCount = if (!creating && !profile!!.isDefault) 3 else 2
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    text = if (busy) "Saving…" else if (creating) "Create profile" else "Save changes",
                    style = TvButtonStyle.Primary,
                    enabled = !busy,
                    modifier = Modifier
                        .tvVerticalScrollItem(scrollController, isBottomItem = true)
                        .strictRowEdges(0, btnCount, blockDown = true),
                    onClick = { save() }
                )
                TvButton(
                    text = "Cancel",
                    style = TvButtonStyle.Secondary,
                    enabled = !busy,
                    modifier = Modifier
                        .tvVerticalScrollItem(scrollController, isBottomItem = true)
                        .strictRowEdges(1, btnCount, blockDown = true),
                    onClick = onClose
                )
                if (!creating && !profile!!.isDefault) {
                    TvButton(
                        text = "Delete",
                        style = TvButtonStyle.Danger,
                        enabled = !busy,
                        modifier = Modifier
                            .tvVerticalScrollItem(scrollController, isBottomItem = true)
                            .strictRowEdges(2, btnCount, blockDown = true),
                        onClick = { confirmDelete = true }
                    )
                }
            }
            }
        }
    }

    if (confirmDelete) {
        TvConfirmDialog(
            title = "Delete profile?",
            message = "This removes ${profile?.name.orEmpty()} and its watch history and list. It cannot be undone.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                remove()
            },
            onDismiss = { confirmDelete = false }
        )
    }
}

@Composable
private fun IconChoice(
    icon: String,
    color: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvDimens.Radius)
    Box(
        modifier = modifier
            .size(52.dp)
            .clip(shape)
            .background(if (focused) MediaHubColors.FocusFill else MediaHubColors.Elevated)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = when {
                    focused -> MediaHubColors.FocusFill
                    selected -> Color(android.graphics.Color.parseColor(color))
                    else -> MediaHubColors.Border
                },
                shape = shape
            )
            .tvClickable(
                focusRequester = focusRequester,
                onFocusChanged = { focused = it },
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = profileGlyph(icon) ?: "★",
            color = if (focused) Color(0xFF07080C) else MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.titleLarge
        )
    }
}

@Composable
private fun ColorChoice(
    hex: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val color = runCatching { Color(android.graphics.Color.parseColor(hex)) }
        .getOrDefault(MediaHubColors.Accent)
    Box(
        modifier = modifier
            .size(if (focused || selected) 44.dp else 38.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (focused) 3.dp else if (selected) 2.dp else 0.dp,
                color = if (focused) MediaHubColors.FocusFill else Color.White,
                shape = CircleShape
            )
            .tvClickable(onFocusChanged = { focused = it }, onClick = onClick)
    )
}
