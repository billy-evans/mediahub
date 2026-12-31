package local.mediahub.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import local.mediahub.mobile.BuildConfig
import local.mediahub.mobile.core.PlatformUpdater
import local.mediahub.mobile.ui.MobileViewModel
import local.mediahub.mobile.ui.theme.MediaHubColors

@Composable
fun SettingsScreen(vm: MobileViewModel) {
    var primary by remember(vm.primaryUrl) { mutableStateOf(vm.primaryUrl) }
    var fallback by remember(vm.fallbackUrl) { mutableStateOf(vm.fallbackUrl) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MediaHubColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "Settings",
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        // Demo Mode Exit Banner
        if (vm.demoMode) {
            Surface(
                color = MediaHubColors.Surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MediaHubColors.Accent),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("DEMO MODE", color = MediaHubColors.Accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                    Text(
                        "You are browsing built-in public-domain Open Movies. Connect your own MediaHub server anytime.",
                        color = MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        onClick = { vm.exitDemoMode() },
                        colors = ButtonDefaults.buttonColors(containerColor = MediaHubColors.Accent, contentColor = MediaHubColors.TextPrimary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Exit Demo / Connect Server", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // Server Auto-Route Card
        Surface(
            color = MediaHubColors.Surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MediaHubColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("SERVER AUTO-ROUTE", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                if (vm.activeRouteLabel.isNotBlank()) {
                    Text(
                        "Active: ${vm.activeRouteLabel}",
                        color = MediaHubColors.Success,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedTextField(
                    value = primary,
                    onValueChange = { primary = it },
                    label = { Text("Primary URL (Tailscale / LAN)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = fallback,
                    onValueChange = { fallback = it },
                    label = { Text("Fallback URL (Public HTTPS)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                vm.primaryProbe?.let { p ->
                    Text(
                        "Primary: ${p.detail}",
                        color = if (p.online) MediaHubColors.Success else MediaHubColors.Danger,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                vm.fallbackProbe?.let { f ->
                    Text(
                        "Fallback: ${f.detail}",
                        color = if (f.online) MediaHubColors.Success else MediaHubColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { vm.saveServers(primary, fallback) },
                        colors = ButtonDefaults.buttonColors(containerColor = MediaHubColors.Accent, contentColor = MediaHubColors.TextPrimary),
                        modifier = Modifier.weight(1f)
                    ) { Text("Save", maxLines = 1, softWrap = false) }
                    OutlinedButton(
                        onClick = { vm.testServers(primary, fallback) },
                        enabled = !vm.testingServers,
                        border = BorderStroke(1.dp, MediaHubColors.BorderStrong),
                        modifier = Modifier.weight(1f)
                    ) { Text(if (vm.testingServers) "Testing…" else "Test Servers", color = MediaHubColors.TextPrimary, maxLines = 1, softWrap = false) }
                }
            }
        }

        // OTA Updates Card (hidden in Play Store distribution flavor)
        if (PlatformUpdater.isSelfUpdateSupported && !vm.demoMode) {
            Surface(
                color = MediaHubColors.Surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MediaHubColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("APP UPDATES", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                    Text(
                        "MediaHub Cinema v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    vm.updateStatus?.let { st ->
                        Text(st, color = MediaHubColors.TextMuted, style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = { vm.checkAndInstallUpdate() },
                        enabled = !vm.updateBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = MediaHubColors.LocalBlue, contentColor = MediaHubColors.TextPrimary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when {
                                vm.updateBusy -> "Working…"
                                vm.availableUpdate != null -> "Install v${vm.availableUpdate!!.versionName}"
                                else -> "Check OTA Update"
                            },
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Account Card
        Surface(
            color = MediaHubColors.Surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MediaHubColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ACCOUNT", color = MediaHubColors.TextDim, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                Text(
                    "Signed in as ${vm.currentUser?.username.orEmpty().ifBlank { "User" }}",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = { vm.signOut() },
                    border = BorderStroke(1.dp, MediaHubColors.Danger),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Sign Out", color = MediaHubColors.Danger, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
