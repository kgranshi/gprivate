package com.example.ui.room

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BuiltInTracks
import com.example.data.CatalogTrack
import com.example.data.CuratedTrack
import com.example.data.PrivateRoom
import kotlin.math.sin

@Composable
fun MusicTab(
    room: PrivateRoom,
    currentUserId: String,
    catalogTracks: List<CatalogTrack>,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    onNextTrack: () -> Unit,
    onSelectTrack: (CuratedTrack) -> Unit,
    onSelectCatalogTrack: (CatalogTrack) -> Unit,
    onStartWatchTogether: (urlOrId: String, title: String) -> Unit,
    onToggleWatchPlayPause: (playing: Boolean, posSec: Long) -> Unit,
    onSeekWatch: (posSec: Long) -> Unit,
    onStopWatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var watchMode by remember(room.watch.videoId.isNotBlank()) {
        mutableStateOf(room.watch.videoId.isNotBlank())
    }
    var youtubeUrlDraft by remember { mutableStateOf("") }
    var youtubeTitleDraft by remember { mutableStateOf("") }

    val music = room.music
    val activeCatalogTrack = catalogTracks.firstOrNull { it.trackId == music.trackId }
    val builtInTrack = BuiltInTracks.all.firstOrNull { it.id == music.trackId }
    val activeTitle = activeCatalogTrack?.title ?: music.trackTitle.ifBlank { BuiltInTracks.all.first().title }
    val activeArtist = activeCatalogTrack?.artist ?: music.artist.ifBlank { BuiltInTracks.all.first().artist }
    val activeMood = activeCatalogTrack?.mood ?: builtInTrack?.mood ?: "MP3 Stream"
    val activeTrackId = activeCatalogTrack?.trackId ?: builtInTrack?.id ?: music.trackId

    val transition = rememberInfiniteTransition(label = "music_wave")
    val wavePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.283f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "phase",
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Mode switcher: Shared Music vs Watch Together (YouTube inside Room)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilterChip(
                selected = !watchMode,
                onClick = { watchMode = false },
                label = { Text("Shared Music") },
                leadingIcon = { Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.weight(1f).testTag("music_mode_audio"),
            )
            FilterChip(
                selected = watchMode,
                onClick = { watchMode = true },
                label = { Text("Watch YouTube") },
                leadingIcon = { Icon(Icons.Filled.OndemandVideo, contentDescription = null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.weight(1f).testTag("music_mode_watch"),
            )
        }

        if (watchMode) {
            if (room.watch.videoId.isNotBlank()) {
                InRoomWatchPlayerCard(
                    watch = room.watch,
                    currentUserId = currentUserId,
                    onTogglePlayPause = onToggleWatchPlayPause,
                    onSeekTo = onSeekWatch,
                    onStopWatch = onStopWatch,
                )
            }

            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.OndemandVideo,
                            contentDescription = "Watch Together",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text("Watch YouTube Together", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "Paste any YouTube link or video ID to watch & sync play/pause together inside this room — zero extra storage used on Cloudflare R2.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = youtubeUrlDraft,
                        onValueChange = { youtubeUrlDraft = it },
                        label = { Text("YouTube URL or Video ID") },
                        placeholder = { Text("https://youtu.be/... or youtube.com/watch?v=...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("watch_youtube_url_input"),
                    )
                    OutlinedTextField(
                        value = youtubeTitleDraft,
                        onValueChange = { youtubeTitleDraft = it },
                        label = { Text("Title (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            onStartWatchTogether(youtubeUrlDraft, youtubeTitleDraft)
                            youtubeUrlDraft = ""
                            youtubeTitleDraft = ""
                        },
                        enabled = youtubeUrlDraft.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("watch_load_button"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.size(6.dp))
                        Text("Load & Watch Together")
                    }
                }
            }
        } else {
            if (room.watch.videoId.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { watchMode = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "YouTube active: ${room.watch.title.ifBlank { "Shared Video" }} (tap to view)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onStopWatch) {
                            Icon(Icons.Filled.Stop, contentDescription = "Stop YouTube", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                        RoundedCornerShape(24.dp),
                    ),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)
                ),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary,
                                            MaterialTheme.colorScheme.secondary,
                                        )
                                    ),
                                    RoundedCornerShape(16.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (music.playing) Icons.Filled.GraphicEq else Icons.Filled.MusicNote,
                                contentDescription = "Now playing",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeTitle,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$activeArtist • $activeMood",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (music.updatedByName.isNotBlank()) {
                                    "${if (music.playing) "Playing" else "Paused"} • controlled by ${music.updatedByName}"
                                } else {
                                    "Shared room audio — either member can control"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    val barColor = MaterialTheme.colorScheme.primary
                    val barSecondary = MaterialTheme.colorScheme.secondary
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        val count = 24
                        val spacing = size.width / count
                        for (i in 0 until count) {
                            val amp = if (music.playing) {
                                0.25f + 0.70f * kotlin.math.abs(sin(wavePhase + i * 0.45f))
                            } else {
                                0.18f
                            }
                            val barH = size.height * amp
                            val x = spacing * i + spacing / 2f
                            drawLine(
                                color = if (i % 2 == 0) barColor else barSecondary,
                                start = Offset(x, (size.height - barH) / 2f),
                                end = Offset(x, (size.height + barH) / 2f),
                                strokeWidth = 6f,
                                cap = StrokeCap.Round,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onStop,
                            modifier = Modifier
                                .size(50.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                                .testTag("music_stop_button"),
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = "Stop shared music")
                        }

                        Spacer(Modifier.size(18.dp))

                        IconButton(
                            onClick = onTogglePlayPause,
                            modifier = Modifier
                                .size(64.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                                .testTag("music_play_pause_button"),
                        ) {
                            Icon(
                                imageVector = if (music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (music.playing) "Pause shared music" else "Play shared music",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(32.dp),
                            )
                        }

                        Spacer(Modifier.size(18.dp))

                        IconButton(
                            onClick = onNextTrack,
                            modifier = Modifier
                                .size(50.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                                .testTag("music_next_button"),
                        ) {
                            Icon(Icons.Filled.SkipNext, contentDescription = "Next track")
                        }
                    }
                }
            }

            if (catalogTracks.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.LibraryMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Admin MP3 Library (${catalogTracks.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                catalogTracks.forEach { track ->
                    val selected = track.trackId == activeTrackId
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectCatalogTrack(track) }
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_track_item_${track.trackId}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${track.artist} • ${track.mood} • MP3",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = if (selected && music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = "Play ${track.title}",
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Text(
                text = "Built-in Ambient Tracks",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )

            BuiltInTracks.all.forEach { track ->
                val selected = track.id == activeTrackId
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelectTrack(track) }
                        .minimumInteractiveComponentSize()
                        .testTag("track_item_${track.id}"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                            Text(
                                text = "${track.artist} • ${track.mood} • ${track.bpmLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = if (selected && music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = "Select ${track.title}",
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
