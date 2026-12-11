package local.mediahub.watchtower.work

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.compose.ui.unit.dp
import local.mediahub.watchtower.domain.Fmt
import local.mediahub.watchtower.domain.Overview

/** The small snapshot the widget renders, written by [WidgetUpdater]. */
object WidgetState {
    private const val FILE = "watchtower_widget"

    data class Snapshot(
        val aiState: String = "unknown",
        val title: String = "—",
        val model: String = "",
        val tool: String = "",
        val elapsedSec: Long = 0,
        val workingCount: Int = 0,
        val dlSpeed: Long = 0,
        val warehousePct: Double = 0.0,
        val alerts: Int = 0,
        val at: Long = 0
    )

    fun save(context: Context, o: Overview) {
        val hero = o.ai.hero
        val s = Snapshot(
            aiState = o.ai.state,
            title = hero?.title ?: "No agent running",
            model = hero?.model ?: "",
            tool = hero?.currentTool ?: hero?.currentStepSummary ?: "",
            elapsedSec = hero?.elapsedSec ?: 0,
            workingCount = o.ai.workingCount,
            dlSpeed = 0,
            warehousePct = o.warehouse?.percent ?: 0.0,
            alerts = o.health.alertCount,
            at = System.currentTimeMillis()
        )
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("json", "${s.aiState}|${s.title}|${s.model}|${s.tool}|${s.elapsedSec}|${s.workingCount}|${s.warehousePct}|${s.alerts}|${s.at}")
            .apply()
    }

    fun load(context: Context): Snapshot {
        val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("json", null) ?: return Snapshot()
        val p = raw.split("|")
        if (p.size < 9) return Snapshot()
        return Snapshot(
            aiState = p[0], title = p[1], model = p[2], tool = p[3],
            elapsedSec = p[4].toLongOrNull() ?: 0, workingCount = p[5].toIntOrNull() ?: 0,
            warehousePct = p[6].toDoubleOrNull() ?: 0.0, alerts = p[7].toIntOrNull() ?: 0,
            at = p[8].toLongOrNull() ?: 0
        )
    }
}

class WatchtowerWidget : GlanceAppWidget() {
    private val bg = ColorProvider(day = Color(0xFF0F1219), night = Color(0xFF0F1219))
    private val accent = ColorProvider(day = Color(0xFFE50914), night = Color(0xFFE50914))
    private val text = ColorProvider(day = Color(0xFFE7EAF3), night = Color(0xFFE7EAF3))
    private val muted = ColorProvider(day = Color(0xFF94A3B8), night = Color(0xFF94A3B8))
    private val green = ColorProvider(day = Color(0xFF22C55E), night = Color(0xFF22C55E))
    private val amber = ColorProvider(day = Color(0xFFF59E0B), night = Color(0xFFF59E0B))
    private val red = ColorProvider(day = Color(0xFFEF4444), night = Color(0xFFEF4444))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val s = WidgetState.load(context)
        provideContent {
            val stateColor = when (s.aiState) {
                "working" -> green; "stalled" -> amber; "failed" -> red; else -> muted
            }
            Column(
                modifier = GlanceModifier.fillMaxSize().background(bg).padding(12.dp)
            ) {
                Row {
                    Text("WATCHTOWER", style = TextStyle(color = accent, fontWeight = FontWeight.Bold))
                    Spacer(GlanceModifier.width(8.dp))
                    Text(s.aiState.uppercase(), style = TextStyle(color = stateColor, fontWeight = FontWeight.Bold))
                }
                Text(
                    s.title.take(46),
                    style = TextStyle(color = text, fontWeight = FontWeight.Medium)
                )
                if (s.model.isNotEmpty()) {
                    Text(s.model + if (s.elapsedSec > 0) " · " + Fmt.duration(s.elapsedSec) else "", style = TextStyle(color = muted))
                }
                Text(
                    "Warehouse ${Fmt.pct(s.warehousePct)} · ${s.alerts} alerts",
                    style = TextStyle(color = muted)
                )
            }
        }
    }
}

class WatchtowerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WatchtowerWidget()
}
