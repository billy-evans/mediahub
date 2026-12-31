package local.mediahub.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import local.mediahub.mobile.core.DemoCatalog
import local.mediahub.mobile.core.MediaItemDto
import local.mediahub.mobile.ui.MobileViewModel
import local.mediahub.mobile.ui.theme.MediaHubColors

@Composable
fun SearchScreen(vm: MobileViewModel) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MediaItemDto>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        val clean = query.trim()
        if (clean.length < 2) {
            results = emptyList()
            loading = false
            return@LaunchedEffect
        }
        delay(280)
        loading = true
        results = if (vm.demoMode) {
            DemoCatalog.search(clean)
        } else {
            runCatching { vm.api.searchSmart(clean, limit = 30) }.getOrDefault(emptyList())
        }
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MediaHubColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Search",
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Movies, TV shows, actors…") },
            leadingIcon = { Icon(Icons.Filled.Search, null, tint = MediaHubColors.TextMuted) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (loading) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MediaHubColors.Accent)
            }
        } else if (query.trim().length >= 2 && results.isEmpty()) {
            Text("No matches found.", color = MediaHubColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(results, key = { "${it.resolvedMediaType}-${it.resolvedId}" }) { item ->
                    PosterTile(
                        item = item,
                        posterUrl = vm.api.imageUrl(item.resolvedPosterPath, "w342"),
                        onClick = { vm.openDetail(item) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
