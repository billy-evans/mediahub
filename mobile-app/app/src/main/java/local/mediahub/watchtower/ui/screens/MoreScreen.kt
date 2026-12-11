package local.mediahub.watchtower.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import local.mediahub.watchtower.ui.components.SectionHeader
import local.mediahub.watchtower.ui.components.ScreenTitle
import local.mediahub.watchtower.ui.nav.AllDestinations
import local.mediahub.watchtower.ui.nav.Destination
import local.mediahub.watchtower.ui.nav.Routes
import local.mediahub.watchtower.ui.theme.*

@Composable
fun MoreScreen(nav: NavHostController) {
    val grouped = AllDestinations.groupBy { it.group }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        item { ScreenTitle("More", "Every console, grouped") }
        grouped.forEach { (group, items) ->
            item { SectionHeader(group) }
            items(items) { dest -> MoreRow(dest) { nav.navigate(dest.route) } }
            item { Spacer(Modifier.height(6.dp)) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun MoreRow(dest: Destination, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(WtSurface)
            .clickable(enabled = dest.implemented) { onClick() }
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            dest.icon, null,
            tint = if (dest.implemented) WtAccent else WtTextFaint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                dest.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (dest.implemented) WtText else WtTextFaint
            )
            if (!dest.implemented) {
                Text("Unavailable in this build", style = MaterialTheme.typography.bodySmall, color = WtTextFaint)
            }
        }
        Icon(
            if (dest.implemented) Icons.Filled.ChevronRight else Icons.Filled.Lock, null,
            tint = WtTextFaint, modifier = Modifier.size(18.dp)
        )
    }
}
