package local.mediahub.watchtower.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import local.mediahub.watchtower.BuildConfig
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.domain.AppUpdate
import local.mediahub.watchtower.ui.theme.*
import java.io.File
import java.security.MessageDigest

/**
 * A blocking screen shown when the server has published a newer build. It is the
 * only thing the app will render until the new version is installed, so an
 * operator who is away cannot keep using a stale console. There is no "skip";
 * the escape hatch is "Check again", which lifts the gate if the server no
 * longer reports a newer version (e.g. it was rolled back).
 */
@Composable
fun UpdateGateScreen(update: AppUpdate, onClear: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(Phase.READY) }
    var progress by remember { mutableStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }
    var canInstall by remember { mutableStateOf(context.packageManager.canRequestPackageInstalls()) }
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                canInstall = context.packageManager.canRequestPackageInstalls()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    fun checkAgain() {
        scope.launch {
            phase = Phase.CHECKING
            when (val r = Graph.repo.appUpdate()) {
                is NetResult.Ok ->
                    if (!r.value.available || r.value.versionCode <= BuildConfig.VERSION_CODE) onClear()
                    else { phase = Phase.READY; error = null }
                is NetResult.Err -> { phase = Phase.READY; error = "Still offline: ${r.message}" }
            }
        }
    }

    fun install() {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        scope.launch {
            phase = Phase.DOWNLOADING; error = null; progress = 0f
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val dest = File(dir, "watchtower-${update.versionCode}.apk")
            when (val r = Graph.repo.downloadUpdate(update.apkPath, dest) { w, t ->
                if (t > 0) progress = (w.toFloat() / t).coerceIn(0f, 1f)
            }) {
                is NetResult.Ok -> {
                    val actual = withContext(Dispatchers.IO) { sha256(dest) }
                    if (update.sha256.isNotBlank() && !actual.equals(update.sha256, ignoreCase = true)) {
                        phase = Phase.READY; error = "Downloaded file failed its checksum — try again."
                    } else {
                        phase = Phase.INSTALLING
                        launchInstaller(context, dest)
                    }
                }
                is NetResult.Err -> { phase = Phase.READY; error = r.message }
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(WtBackground).padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = WtSurface,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, WtBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.fillMaxWidth().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Filled.SystemUpdate, null, tint = WtAccent, modifier = Modifier.size(52.dp))
                Spacer(Modifier.height(14.dp))
                Text("MediaHub Update Ready", style = MaterialTheme.typography.headlineSmall, color = WtText)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Version ${update.versionName.ifBlank { update.versionCode.toString() }} " +
                        "(Build ${update.versionCode}) is ready. Currently on Build ${BuildConfig.VERSION_CODE}.",
                    style = MaterialTheme.typography.bodyMedium, color = WtTextMuted, textAlign = TextAlign.Center
                )
                if (update.notes.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(update.notes, style = MaterialTheme.typography.bodySmall, color = WtTextMuted, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(20.dp))

                when (phase) {
                    Phase.DOWNLOADING -> {
                        LinearProgressIndicator(
                            progress = { progress },
                            color = WtAccent,
                            trackColor = WtElevated,
                            modifier = Modifier.fillMaxWidth().height(8.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("Downloading & verifying SHA-256… ${(progress * 100).toInt()}%", color = WtTextMuted, style = MaterialTheme.typography.bodySmall)
                    }
                    Phase.INSTALLING -> {
                        Text(
                            "Tap Install in the system prompt to finish updating.",
                            color = WtTextMuted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { install() },
                            colors = ButtonDefaults.buttonColors(containerColor = WtAccent, contentColor = WtText)
                        ) { Text("Reopen Installer") }
                    }
                    else -> {
                        Button(
                            onClick = { install() },
                            colors = ButtonDefaults.buttonColors(containerColor = WtAccent, contentColor = WtText),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (canInstall) "Update Now (1-Click)" else "Allow Installs, Then Retry")
                        }
                    }
                }

                error?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, color = WtDanger, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                }

                Spacer(Modifier.height(12.dp))
                TextButton(onClick = { checkAgain() }, enabled = phase != Phase.CHECKING) {
                    Text(if (phase == Phase.CHECKING) "Checking…" else "Check again", color = WtTextFaint)
                }
            }
        }
    }
}

private enum class Phase { READY, CHECKING, DOWNLOADING, INSTALLING }

private fun launchInstaller(context: Context, apk: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

private fun sha256(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buf = ByteArray(64 * 1024)
        while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}
