package local.mediahub.tv.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import local.mediahub.tv.ui.theme.MediaHubColors
import local.mediahub.tv.ui.theme.TvDimens
import java.util.concurrent.atomic.AtomicLong

data class ToastMessage(val id: Long, val text: String, val isError: Boolean)

/**
 * Screen-scoped toast controller. Toasts stack bottom-centre exactly like the
 * web app and dismiss themselves; errors stay long enough to actually read.
 */
class ToastState {
    private val counter = AtomicLong()
    val messages = mutableStateListOf<ToastMessage>()

    fun show(text: String, isError: Boolean = false) {
        if (text.isBlank()) return
        val message = ToastMessage(counter.incrementAndGet(), text, isError)
        messages.add(message)
        while (messages.size > 3) messages.removeAt(0)
    }

    fun info(text: String) = show(text, isError = false)

    fun success(text: String) = show(text, isError = false)

    fun error(text: String) = show(text, isError = true)

    fun dismiss(id: Long) {
        messages.removeAll { it.id == id }
    }
}

@Composable
fun ToastHost(state: ToastState, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(
            modifier = Modifier.padding(bottom = 34.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            state.messages.forEach { message ->
                LaunchedEffect(message.id) {
                    delay(if (message.isError) 4200 else 2600)
                    state.dismiss(message.id)
                }
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 }
                ) {
                    val shape = RoundedCornerShape(TvDimens.RadiusPill)
                    Text(
                        text = message.text,
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .clip(shape)
                            .background(Color(0xF2171C28))
                            .border(
                                1.dp,
                                if (message.isError) MediaHubColors.Danger.copy(alpha = 0.6f)
                                else MediaHubColors.BorderStrong,
                                shape
                            )
                            .padding(horizontal = 20.dp, vertical = 9.dp),
                        color = if (message.isError) Color(0xFFFECACA) else MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    )
                }
            }
        }
    }
}
