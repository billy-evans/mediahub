package local.mediahub.tv.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.unit.dp
import local.mediahub.tv.core.ProfileDto
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.components.LocalTvDesignConfig
import local.mediahub.tv.ui.components.MediaHubBrandMark
import local.mediahub.tv.ui.components.ProfileCard
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.TvDialogShell
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.enterOnAppear
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.theme.MediaHubColors

@Composable
fun ProfileGate(
    vm: AppViewModel,
    allowDismiss: Boolean,
    onDismiss: () -> Unit,
    onSettings: (() -> Unit)? = null
) {
    val profiles = vm.profiles?.profiles.orEmpty()
    var editing by remember { mutableStateOf<ProfileDto?>(null) }
    var creating by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }
    val layoutId = LocalTvDesignConfig.current.profilesLayout

    // The remote must land inside the gate, not stay on the chip behind it.
    if (layoutId == "profiles-classic" || layoutId.isBlank()) {
        RequestFocusOnAppear(firstFocus, profiles.size)
    }

    if (creating || editing != null) {
        androidx.activity.compose.BackHandler { creating = false; editing = null }
        ProfileEditor(
            vm = vm,
            profile = editing,
            onClose = { creating = false; editing = null }
        )
        return
    }

    // A dialog, not an in-place overlay: it gets its own window, which is what
    // makes the remote land on a profile the moment the panel appears.
    TvDialogShell(onDismiss = { if (allowDismiss) onDismiss() }) {
        ProfileGateBody(
            vm = vm,
            profiles = profiles,
            managing = managing,
            firstFocus = firstFocus,
            onToggleManage = { managing = !managing },
            onEdit = { editing = it },
            onCreate = { creating = true },
            allowDismiss = allowDismiss,
            onDismiss = onDismiss,
            onSettings = onSettings
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileGateBody(
    vm: AppViewModel,
    profiles: List<ProfileDto>,
    managing: Boolean,
    firstFocus: FocusRequester,
    onToggleManage: () -> Unit,
    onEdit: (ProfileDto) -> Unit,
    onCreate: () -> Unit,
    allowDismiss: Boolean,
    onDismiss: () -> Unit,
    onSettings: (() -> Unit)?
) {
    ScreenAtmosphere {
        val layoutId = LocalTvDesignConfig.current.profilesLayout
        if (layoutId != "profiles-classic" && layoutId.isNotBlank()) {
            val actions = buildList {
                add(ProfileActionItem("Add profile", TvButtonStyle.Primary, onCreate))
                add(ProfileActionItem(if (managing) "Done" else "Manage profiles", TvButtonStyle.Secondary, onToggleManage))
                if (onSettings != null) add(ProfileActionItem("Settings", TvButtonStyle.Ghost, onSettings))
                if (allowDismiss) add(ProfileActionItem("Cancel", TvButtonStyle.Secondary, onDismiss))
                add(ProfileActionItem("Sign out", TvButtonStyle.Danger) { vm.signOut() })
            }
            ProfileAdaptiveBody(
                layoutId = layoutId,
                model = ProfileSurfaceModel(
                    title = "Who's watching?",
                    subtitle = if (managing) "Choose a profile to edit. Hold OK also works."
                    else "Hold OK on a profile to rename or delete it.",
                    footerHint = "",
                    profiles = profiles,
                    activeId = vm.profiles?.activeProfileId ?: 0,
                    managing = managing,
                    focusTick = 0,
                    actions = actions
                ),
                callbacks = ProfileSurfaceCallbacks(
                    onProfileClick = { profile ->
                        if (managing) {
                            onEdit(profile)
                        } else {
                            vm.switchProfile(profile.id)
                            onDismiss()
                        }
                    },
                    onProfileLongClick = { profile -> onEdit(profile) }
                )
            )
        } else {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 1200.dp)
                .padding(horizontal = 64.dp)
                .enterOnAppear(offsetY = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MediaHubBrandMark(compact = true)
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Who's watching?",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineLarge
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (managing) "Choose a profile to edit. Hold OK also works."
                else "Hold OK on a profile to rename or delete it.",
                color = MediaHubColors.TextDim,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(18.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                maxItemsInEachRow = 6
            ) {
                profiles.forEachIndexed { index, profile ->
                    val col = index % 6
                    val row = index / 6
                    ProfileCard(
                        profile = profile,
                        selected = profile.id == vm.profiles?.activeProfileId,
                        focusRequester = if (index == 0) firstFocus else null,
                        modifier = Modifier.blockDpadEdges(
                            left = col == 0,
                            right = col == 5 || index == profiles.lastIndex,
                            up = row == 0
                        ),
                        onClick = {
                            if (managing) {
                                onEdit(profile)
                            } else {
                                vm.switchProfile(profile.id)
                                onDismiss()
                            }
                        },
                        onLongClick = { onEdit(profile) }
                    )
                }
            }

            Spacer(Modifier.height(26.dp))
            val actionCount = 3 + (if (onSettings != null) 1 else 0) + (if (allowDismiss) 1 else 0)
            var actionIdx = 0
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    text = "Add profile",
                    style = TvButtonStyle.Primary,
                    modifier = Modifier.strictRowEdges(actionIdx++, actionCount, blockDown = true),
                    onClick = onCreate
                )
                TvButton(
                    text = if (managing) "Done" else "Manage profiles",
                    style = TvButtonStyle.Secondary,
                    modifier = Modifier.strictRowEdges(actionIdx++, actionCount, blockDown = true),
                    onClick = onToggleManage
                )
                if (onSettings != null) {
                    TvButton(
                        text = "Settings",
                        style = TvButtonStyle.Ghost,
                        modifier = Modifier.strictRowEdges(actionIdx++, actionCount, blockDown = true),
                        onClick = onSettings
                    )
                }
                if (allowDismiss) {
                    TvButton(
                        text = "Cancel",
                        style = TvButtonStyle.Secondary,
                        modifier = Modifier.strictRowEdges(actionIdx++, actionCount, blockDown = true),
                        onClick = onDismiss
                    )
                }
                TvButton(
                    text = "Sign out",
                    style = TvButtonStyle.Danger,
                    modifier = Modifier.strictRowEdges(actionIdx, actionCount, blockDown = true),
                    onClick = { vm.signOut() }
                )
            }
        }
        }
    }
}
