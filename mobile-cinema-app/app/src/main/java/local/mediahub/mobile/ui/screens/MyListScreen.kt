package local.mediahub.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import local.mediahub.mobile.ui.MobileViewModel
import local.mediahub.mobile.ui.theme.MediaHubColors

@Composable
fun MyListScreen(vm: MobileViewModel) {
    LaunchedEffect(Unit) { vm.refreshWatchlist() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MediaHubColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "My List",
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = { vm.refreshWatchlist() }) {
                Icon(Icons.Filled.Refresh, "Refresh", tint = MediaHubColors.TextPrimary)
            }
        }

        if (vm.watchlistLoading && vm.watchlist.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MediaHubColors.Accent)
            }
        } else if (vm.watchlist.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Your list is empty.", color = MediaHubColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(vm.watchlist, key = { "${it.resolvedMediaType}-${it.resolvedId}" }) { item ->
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
