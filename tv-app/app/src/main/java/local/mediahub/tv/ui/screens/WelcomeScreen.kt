package local.mediahub.tv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.WelcomePolicy
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.MediaHubBrandMark
import local.mediahub.tv.ui.components.ProfileCard
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.enterOnAppear
import local.mediahub.tv.ui.theme.MediaHubColors

/**
 * The boot screen shown when the app has not been used for a while.
 *
 * It greets the viewer and doubles as a profile changer: OK on a profile
 * switches to it and enters the app, while Continue carries on with the
 * profile that was already active. "Manage profiles" opens the full gate for
 * adding, editing or signing out.
 *
 * Back behaves like Continue — this is a welcome, not a lock screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WelcomeScreen(vm: AppViewModel) {
    val profiles = vm.profiles?.profiles.orEmpty()
    val activeId = vm.profiles?.activeProfileId ?: vm.me?.user?.activeProfileId ?: 0
    val activeIndex = profiles.indexOfFirst { it.id == activeId }.coerceAtLeast(0)

    // One focus target per profile so the remote lands on the active one.
    val focuses = remember(profiles.size) { List(profiles.size) { FocusRequester() } }
    val continueFocus = remember { FocusRequester() }

    var managing by remember { mutableStateOf(false) }
    // Bumped when the gate closes. The gate takes focus while it is up, so on
    // the way back the profile row has to claim it again — otherwise the first
    // D-pad press is spent just putting focus somewhere in the welcome screen.
    var focusTick by remember { mutableStateOf(0) }
    val layoutId = LocalTvDesignConfig.current.profilesLayout

    if (profiles.isNotEmpty() && (layoutId == "profiles-classic" || layoutId.isBlank())) {
        RequestFocusOnAppear(focuses[activeIndex], key = profiles.size to focusTick)
    }

    BackHandler { vm.dismissWelcome() }

    if (managing) {
        ProfileGate(
            vm = vm,
            allowDismiss = true,
            onDismiss = { managing = false; focusTick++ },
            onSettings = null
        )
        return
    }

    // A moment frozen at first composition: the "how long has it been" line
    // must not tick while the user reads it.
    val now = remember { System.currentTimeMillis() }

    ScreenAtmosphere {
        if (layoutId != "profiles-classic" && layoutId.isNotBlank()) {
            val subtitle = buildString {
                val since = WelcomePolicy.timeSince(vm.lastOpenedAtMs, now)
                if (since.isNotEmpty()) append(since).append(' ')
                append("Pick a profile to carry on.")
            }
            ProfileAdaptiveBody(
                layoutId = layoutId,
                model = ProfileSurfaceModel(
                    title = "Welcome back",
                    subtitle = subtitle,
                    footerHint = "◀ ▶ choose a profile     OK continue     Back skip",
                    profiles = profiles,
                    activeId = activeId,
                    managing = false,
                    focusTick = focusTick,
                    actions = listOf(
                        ProfileActionItem("Continue", TvButtonStyle.Primary) { vm.dismissWelcome() },
                        ProfileActionItem("Manage profiles", TvButtonStyle.Secondary) { managing = true }
                    )
                ),
                callbacks = ProfileSurfaceCallbacks(
                    onProfileClick = { profile ->
                        if (profile.id == activeId) vm.dismissWelcome()
                        else vm.switchProfile(profile.id)
                    }
                )
            )
        } else {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .enterOnAppear(offsetY = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MediaHubBrandMark(compact = true)

            Spacer(Modifier.height(22.dp))
            Text(
                text = "Welcome back",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = buildString {
                    val since = WelcomePolicy.timeSince(vm.lastOpenedAtMs, now)
                    if (since.isNotEmpty()) append(since).append(' ')
                    append("Pick a profile to carry on.")
                },
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodyLarge
            )

            Spacer(Modifier.height(30.dp))
            Text(
                text = "Who's watching?",
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp
                )
            )
            Spacer(Modifier.height(14.dp))

            FlowRow(
                modifier = Modifier.widthIn(max = 1200.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                maxItemsInEachRow = 6
            ) {
                profiles.forEachIndexed { index, profile ->
                    ProfileCard(
                        profile = profile,
                        selected = profile.id == activeId,
                        focusRequester = focuses[index],
                        width = 132.dp,
                        avatarSize = 56,
                        onClick = {
                            if (profile.id == activeId) vm.dismissWelcome()
                            else vm.switchProfile(profile.id)
                        }
                    )
                }
            }

            Spacer(Modifier.height(30.dp))
            Row(
                modifier = Modifier.onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                        focuses.getOrNull(activeIndex)?.let { runCatching { it.requestFocus() } }
                        true
                    } else {
                        false
                    }
                },
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TvButton(
                    text = "Continue",
                    focusRequester = continueFocus,
                    style = TvButtonStyle.Primary,
                    onClick = { vm.dismissWelcome() }
                )
                TvButton(
                    text = "Manage profiles",
                    style = TvButtonStyle.Secondary,
                    onClick = { managing = true }
                )
            }

            Spacer(Modifier.height(22.dp))
            Text(
                text = "◀ ▶ choose a profile     OK continue     Back skip",
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodySmall
            )
        }
        }
    }
}
