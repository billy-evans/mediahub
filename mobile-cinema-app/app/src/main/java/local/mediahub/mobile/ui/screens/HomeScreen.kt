package local.mediahub.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import local.mediahub.mobile.core.MediaItemDto
import local.mediahub.mobile.ui.MobileViewModel
import local.mediahub.mobile.ui.theme.MediaHubColors

@Composable
fun HomeScreen(vm: MobileViewModel) {
    val featured = vm.homeRows.firstOrNull()?.items?.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MediaHubColors.Background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "MEDIAHUB",
                        color = MediaHubColors.Accent,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (vm.activeRouteLabel.isNotBlank()) {
                        Surface(
                            color = MediaHubColors.Elevated,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, MediaHubColors.Border)
                        ) {
                            Text(
                                vm.activeRouteLabel,
                                color = MediaHubColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                IconButton(onClick = { vm.refreshHome() }) {
                    Icon(Icons.Filled.Refresh, "Refresh", tint = MediaHubColors.TextPrimary)
                }
            }
        }

        if (vm.homeLoading && vm.homeRows.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MediaHubColors.Accent)
                }
            }
        } else if (vm.homeError != null && vm.homeRows.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(vm.homeError.orEmpty(), color = MediaHubColors.Danger, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { vm.refreshHome() }) { Text("Retry") }
                }
            }
        } else {
            featured?.let { hero ->
                item {
                    HeroBannerCard(
                        item = hero,
                        backdropUrl = vm.api.imageUrl(hero.resolvedBackdropPath ?: hero.resolvedPosterPath, "w780"),
                        onOpen = { vm.openDetail(hero) }
                    )
                }
            }

            items(vm.homeRows, key = { it.id.ifBlank { it.title } }) { row ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = row.title,
                        color = MediaHubColors.TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(row.items, key = { "${row.id}-${it.resolvedMediaType}-${it.resolvedId}" }) { item ->
                            PosterTile(
                                item = item,
                                posterUrl = vm.api.imageUrl(item.resolvedPosterPath, "w342"),
                                onClick = { vm.openDetail(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroBannerCard(
    item: MediaItemDto,
    backdropUrl: String?,
    onOpen: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(210.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MediaHubColors.Surface)
            .clickable(onClick = onOpen)
    ) {
        if (backdropUrl != null) {
            AsyncImage(
                model = backdropUrl,
                contentDescription = item.resolvedTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(MediaHubColors.Background.copy(alpha = 0.15f), MediaHubColors.Scrim)
                    )
                )
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                item.resolvedTitle,
                color = MediaHubColors.TextPrimary,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onOpen,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MediaHubColors.Accent,
                        contentColor = MediaHubColors.TextPrimary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Watch", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
                if (item.year.isNotBlank()) {
                    Text(item.year, color = MediaHubColors.TextMuted, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
fun PosterTile(
    item: MediaItemDto,
    posterUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(114.dp)
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(MediaHubColors.Surface)
        ) {
            if (posterUrl != null) {
                AsyncImage(
                    model = posterUrl,
                    contentDescription = item.resolvedTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Text(
            text = item.resolvedTitle,
            color = MediaHubColors.TextPrimary,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
