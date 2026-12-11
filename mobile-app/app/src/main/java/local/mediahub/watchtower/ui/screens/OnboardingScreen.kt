package local.mediahub.watchtower.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import local.mediahub.watchtower.data.NetResult
import local.mediahub.watchtower.di.Graph
import local.mediahub.watchtower.ui.components.SecureScreen
import local.mediahub.watchtower.ui.components.SectionHeader
import local.mediahub.watchtower.ui.components.WatchCard
import local.mediahub.watchtower.ui.theme.*

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    SecureScreen()
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf("http://192.168.1.100:3001") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var diagId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        server = Graph.prefs.currentServerUrl()
        username = Graph.prefs.currentUsername()
    }

    val isProd = server.contains(":3000")
    val cleartextWarning = server.startsWith("http://") &&
        !server.contains("192.168.") && !server.contains("10.0.2.2") && !server.contains("127.0.0.1") && !server.contains("100.")

    Column(
        Modifier.fillMaxSize().background(WtBackground).verticalScroll(rememberScrollState()).padding(20.dp)
    ) {
        Spacer(Modifier.height(32.dp))
        Text("MediaHub", style = MaterialTheme.typography.labelMedium, color = WtAccent)
        Text("Watchtower", style = MaterialTheme.typography.displaySmall, color = WtText)
        Text("The whole operation, in your pocket.", style = MaterialTheme.typography.bodyMedium, color = WtTextMuted)
        Spacer(Modifier.height(24.dp))

        WatchCard {
            SectionHeader("Server profile")
            OutlinedTextField(
                value = server, onValueChange = { server = it },
                label = { Text("Server URL") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (isProd) "This is the PRODUCTION server (:3000). Destructive actions will be extra-guarded."
                else "This is the STAGING server (:3001). Safe for tests.",
                style = MaterialTheme.typography.bodySmall,
                color = if (isProd) WtWarning else WtInfo
            )
            if (cleartextWarning) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Warning: this is a plain-HTTP address outside the private ranges. Prefer a LAN or Tailscale address.",
                    style = MaterialTheme.typography.bodySmall, color = WtDanger
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        WatchCard {
            SectionHeader("Admin sign-in")
            OutlinedTextField(
                value = username, onValueChange = { username = it },
                label = { Text("Username") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = password, onValueChange = { password = it },
                label = { Text("Password") }, singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, null)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "The password is used once to obtain a session and is never stored on the device.",
                style = MaterialTheme.typography.bodySmall, color = WtTextFaint
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    scope.launch {
                        busy = true; error = null; diagId = null
                        val env = if (server.contains(":3001")) "staging" else "production"
                        val res = Graph.repo.signIn(server.trim(), env, username.trim(), password)
                        when (res) {
                            is NetResult.Ok -> {
                                Graph.prefs.setServer(server.trim(), env)
                                Graph.prefs.setUsername(res.value.username)
                                Graph.prefs.setOnboarded(true)
                                password = ""
                                onDone()
                            }
                            is NetResult.Err -> { error = res.message; diagId = res.diagnosticId }
                        }
                        busy = false
                    }
                },
                enabled = !busy && server.isNotBlank() && username.isNotBlank() && password.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (busy) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = WtText); Spacer(Modifier.width(10.dp)) }
                Text(if (busy) "Signing in…" else "Test connection & sign in")
            }
            if (error != null) {
                Spacer(Modifier.height(10.dp))
                Text(error!!, style = MaterialTheme.typography.bodySmall, color = WtDanger)
                if (diagId != null) Text("diagnostic $diagId", style = local.mediahub.watchtower.ui.theme.MonoSmall, color = WtTextFaint)
            }
        }

        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(WtSurface).padding(14.dp)) {
            Column {
                Text("Read-only by default on production", style = MaterialTheme.typography.titleSmall, color = WtText)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Watchtower treats production as read-only until you opt in per action, and every write is confirmed, audited and reversible where possible.",
                    style = MaterialTheme.typography.bodySmall, color = WtTextMuted
                )
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}
