package local.mediahub.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import local.mediahub.tv.ui.components.CinemaPanel
import local.mediahub.tv.ui.components.MediaHubBrandMark
import local.mediahub.tv.ui.components.RequestFocusOnAppear
import local.mediahub.tv.core.LinkStartResponse
import local.mediahub.tv.ui.AppViewModel
import local.mediahub.tv.ui.components.QrCode
import local.mediahub.tv.ui.components.ScreenAtmosphere
import local.mediahub.tv.ui.components.TvButton
import local.mediahub.tv.ui.components.TvButtonStyle
import local.mediahub.tv.ui.components.ToastHost
import local.mediahub.tv.ui.components.blockDpadEdges
import local.mediahub.tv.ui.components.strictRowEdges
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens

private enum class AuthMode { Choose, Link, Password }

@Composable
fun AuthScreen(vm: AppViewModel, onOpenSettings: () -> Unit) {
    var mode by remember { mutableStateOf(AuthMode.Choose) }

    ScreenAtmosphere {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CinemaPanel(
                cornerRadius = TvDimens.RadiusLarge,
                modifier = Modifier
                    .padding(horizontal = 64.dp, vertical = 32.dp)
                    .width(820.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 40.dp, vertical = 34.dp)
                ) {
                    MediaHubBrandMark(compact = false)
                    Spacer(Modifier.height(20.dp))

                    when (mode) {
                        AuthMode.Choose -> ChoosePanel(
                            onLink = { mode = AuthMode.Link },
                            onPassword = { mode = AuthMode.Password },
                            onDemoMode = { vm.enterDemoMode() },
                            onSettings = onOpenSettings,
                            serverUrl = vm.serverUrl
                        )

                        AuthMode.Link -> LinkPanel(vm = vm, onBack = { mode = AuthMode.Choose })
                        AuthMode.Password -> PasswordPanel(vm = vm, onBack = { mode = AuthMode.Choose })
                    }
                }
            }
        }

        ToastHost(vm.toasts)
    }
}

@Composable
private fun ChoosePanel(
    onLink: () -> Unit,
    onPassword: () -> Unit,
    onDemoMode: () -> Unit,
    onSettings: () -> Unit,
    serverUrl: String
) {
    Text(
        text = "Sign in to your hub",
        color = MediaHubColors.TextPrimary,
        style = MaterialTheme.typography.headlineLarge
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = "Use a code from your phone — no remote typing — or enter your account details.",
        color = MediaHubColors.TextMuted,
        style = MaterialTheme.typography.bodyLarge
    )
    Spacer(Modifier.height(24.dp))
    // Explicit left/right between the choices. Geometric focus search did
    // not move reliably between buttons on the TV, so every horizontal hop
    // is wired explicitly.
    val linkFocus = remember { FocusRequester() }
    val passFocus = remember { FocusRequester() }
    val demoFocus = remember { FocusRequester() }
    RequestFocusOnAppear(linkFocus)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TvButton(
            text = "Sign in with a code",
            icon = Icons.Rounded.Link,
            style = TvButtonStyle.Primary,
            focusRequester = linkFocus,
            modifier = Modifier
                .blockDpadEdges(left = true, up = true)
                .focusProperties { right = passFocus },
            onClick = onLink
        )
        TvButton(
            text = "Username & password",
            icon = Icons.Rounded.Key,
            style = TvButtonStyle.Secondary,
            focusRequester = passFocus,
            modifier = Modifier
                .blockDpadEdges(up = true)
                .focusProperties {
                    left = linkFocus
                    right = demoFocus
                },
            onClick = onPassword
        )
        TvButton(
            text = "Try Demo Mode",
            icon = Icons.Rounded.PlayArrow,
            style = TvButtonStyle.Secondary,
            focusRequester = demoFocus,
            modifier = Modifier
                .blockDpadEdges(right = true, up = true)
                .focusProperties { left = passFocus },
            onClick = onDemoMode
        )
    }
    Spacer(Modifier.height(20.dp))
    Text(
        text = "Server: $serverUrl",
        color = MediaHubColors.TextDim,
        style = MaterialTheme.typography.bodySmall
    )
    Spacer(Modifier.height(8.dp))
    TvButton(
        text = "Change server",
        style = TvButtonStyle.Ghost,
        modifier = Modifier.blockDpadEdges(left = true, right = true, down = true),
        onClick = onSettings
    )
}

@Composable
private fun LinkPanel(vm: AppViewModel, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    var session by remember { mutableStateOf<LinkStartResponse?>(null) }
    var status by remember { mutableStateOf("Starting…") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            val deviceId = vm.container.settings.ensureDeviceId()
            session = vm.hub.startLink(deviceId, vm.deviceName)
            status = "Waiting for approval"
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message
            status = ""
        }
    }

    LaunchedEffect(session?.pollToken) {
        val token = session?.pollToken ?: return@LaunchedEffect
        while (true) {
            delay(2000)
            try {
                val result = vm.hub.pollLink(token)
                when (result.status) {
                    "approved" -> {
                        vm.finishLinkSignIn { message -> if (message != null) error = message }
                        return@LaunchedEffect
                    }
                    "expired" -> {
                        status = "Code expired"
                        error = "Ask the TV for a new code."
                        return@LaunchedEffect
                    }
                }
                status = "Waiting for approval"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "Waiting for approval"
            }
        }
    }

    Text(
        text = "Sign in with a code",
        color = MediaHubColors.TextPrimary,
        style = MaterialTheme.typography.headlineLarge
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = "Open the link on your phone and approve this TV.",
        color = MediaHubColors.TextMuted,
        style = MaterialTheme.typography.bodyLarge
    )
    Spacer(Modifier.height(20.dp))

    val code = session?.code
    if (code != null) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(30.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(TvDimens.RadiusLarge))
                        .background(MediaHubColors.Elevated)
                        .padding(horizontal = 28.dp, vertical = 22.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    code.forEach { char ->
                        Text(
                            text = char.toString(),
                            color = MediaHubColors.TextPrimary,
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontSize = 42.sp,
                                letterSpacing = 2.sp
                            )
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = session?.linkUrl.orEmpty(),
                    color = MediaHubColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Or enter the code at ${session?.linkHost.orEmpty()}",
                    color = MediaHubColors.TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            session?.linkUrl?.takeIf { it.isNotBlank() }?.let { link ->
                QrCode(text = link, size = 150.dp, caption = "Scan with your phone")
            }
        }
    }

    Spacer(Modifier.height(14.dp))
    Text(
        text = error ?: status,
        color = if (error != null) Color(0xFFFECACA) else MediaHubColors.TextDim,
        style = MaterialTheme.typography.bodyMedium
    )
    Spacer(Modifier.height(18.dp))
    val linkBtnCount = if (error != null) 2 else 1
    val backFocus = remember { FocusRequester() }
    RequestFocusOnAppear(backFocus, key = "link-back")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TvButton(
            text = "Back",
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            style = TvButtonStyle.Secondary,
            focusRequester = backFocus,
            modifier = Modifier.strictRowEdges(0, linkBtnCount, blockUp = true, blockDown = true),
            onClick = onBack
        )
        if (error != null) {
            TvButton(
                text = "Try again",
                style = TvButtonStyle.Primary,
                modifier = Modifier.strictRowEdges(1, linkBtnCount, blockUp = true, blockDown = true),
                onClick = {
                    error = null
                    session = null
                    status = "Starting…"
                }
            )
        }
    }
}

@Composable
private fun PasswordPanel(vm: AppViewModel, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val userFocus = remember { FocusRequester() }
    val passFocus = remember { FocusRequester() }
    val signInFocus = remember { FocusRequester() }

    RequestFocusOnAppear(userFocus)

    Text(
        text = "Username & password",
        color = MediaHubColors.TextPrimary,
        style = MaterialTheme.typography.headlineLarge
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = "Your MediaHub account details.",
        color = MediaHubColors.TextMuted,
        style = MaterialTheme.typography.bodyLarge
    )
    Spacer(Modifier.height(18.dp))

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = MediaHubColors.TextPrimary,
        unfocusedTextColor = MediaHubColors.TextPrimary,
        focusedBorderColor = MediaHubColors.TextPrimary,
        unfocusedBorderColor = MediaHubColors.Border,
        focusedLabelColor = MediaHubColors.TextMuted,
        unfocusedLabelColor = MediaHubColors.TextDim,
        cursorColor = MediaHubColors.Accent,
        focusedContainerColor = MediaHubColors.Elevated,
        unfocusedContainerColor = MediaHubColors.Elevated
    )

    OutlinedTextField(
        value = username,
        onValueChange = { username = it },
        label = { Text("Username") },
        singleLine = true,
        colors = fieldColors,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        modifier = Modifier
            .width(360.dp)
            .focusRequester(userFocus)
            .blockDpadEdges(up = true)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                    runCatching { passFocus.requestFocus() }
                    true
                } else {
                    false
                }
            }
    )
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text("Password") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        colors = fieldColors,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done
        ),
        modifier = Modifier
            .width(360.dp)
            .focusRequester(passFocus)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
                    runCatching { signInFocus.requestFocus() }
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
            style = MaterialTheme.typography.bodySmall
        )
    }

    Spacer(Modifier.height(16.dp))
    val signInEnabled = !busy && username.isNotBlank() && password.isNotBlank()
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TvButton(
            text = if (busy) "Signing in…" else "Sign in",
            style = TvButtonStyle.Primary,
            enabled = signInEnabled,
            focusRequester = signInFocus,
            modifier = Modifier.strictRowEdges(0, 2, blockDown = true),
            onClick = {
                busy = true
                error = null
                vm.signIn(username, password) { message ->
                    busy = false
                    error = message
                }
            }
        )
        TvButton(
            text = "Back",
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            style = TvButtonStyle.Secondary,
            modifier = Modifier.strictRowEdges(if (signInEnabled) 1 else 0, if (signInEnabled) 2 else 1, blockDown = true),
            onClick = onBack
        )
    }
}
