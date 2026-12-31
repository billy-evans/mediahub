package local.mediahub.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import local.mediahub.mobile.ui.MobileViewModel
import local.mediahub.mobile.ui.theme.MediaHubColors

@Composable
fun SetupAuthScreen(vm: MobileViewModel) {
    var primary by remember(vm.primaryUrl) { mutableStateOf(vm.primaryUrl) }
    var fallback by remember(vm.fallbackUrl) { mutableStateOf(vm.fallbackUrl) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MediaHubColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "MEDIAHUB CINEMA",
            color = MediaHubColors.Accent,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            softWrap = false
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Connect to your MediaHub server",
            color = MediaHubColors.TextMuted,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(22.dp))

        Surface(
            color = MediaHubColors.Surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MediaHubColors.BorderStrong),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = primary,
                    onValueChange = { primary = it },
                    label = { Text("Primary Server URL (Tailscale or LAN)") },
                    placeholder = { Text("https://your-server.example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = fallback,
                    onValueChange = { fallback = it },
                    label = { Text("Fallback Server URL (Optional HTTPS)") },
                    placeholder = { Text("https://fallback.example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                HorizontalDivider(color = MediaHubColors.Border)
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )

                vm.authError?.let { err ->
                    Text(err, color = MediaHubColors.Danger, style = MaterialTheme.typography.bodySmall)
                }

                Button(
                    onClick = { vm.signIn(primary, fallback, username, password) },
                    enabled = !vm.authBusy && primary.isNotBlank() && username.isNotBlank() && password.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MediaHubColors.Accent,
                        contentColor = MediaHubColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text(
                        if (vm.authBusy) "Connecting…" else "Sign In",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                OutlinedButton(
                    onClick = { vm.enterDemoMode() },
                    enabled = !vm.authBusy,
                    border = BorderStroke(1.dp, MediaHubColors.BorderStrong),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Text(
                        "Try Demo Mode",
                        color = MediaHubColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
