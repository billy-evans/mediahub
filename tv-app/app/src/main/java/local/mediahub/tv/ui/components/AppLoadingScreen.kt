package local.mediahub.tv.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import local.mediahub.tv.ui.theme.MediaHubColors

/**
 * The screen the whole app loads behind: after the intro, before the homepage.
 *
 * The nav bar, billboard and shelves are already composed underneath — this
 * simply covers them until the first home payload is in, then fades away.
 */
@Composable
fun AppLoadingScreen() {
    ScreenAtmosphere {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            MediaHubBrandMark(compact = false)
            Spacer(Modifier.height(22.dp))
            LinearProgressIndicator(
                color = MediaHubColors.Accent,
                trackColor = Color(0x26FFFFFF),
                modifier = Modifier
                    .width(168.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(100.dp))
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Preparing your library…",
                color = MediaHubColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
