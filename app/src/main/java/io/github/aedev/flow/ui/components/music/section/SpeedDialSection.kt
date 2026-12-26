package io.github.aedev.flow.ui.components.music.section

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.dedupeCanonicalSongs
import io.github.aedev.flow.ui.components.music.common.MusicArtworkImage
import io.github.aedev.flow.ui.components.music.common.MusicNowPlayingOverlay
import io.github.aedev.flow.ui.components.music.common.isTrackPlaying
import io.github.aedev.flow.ui.components.music.header.MusicSectionAction
import io.github.aedev.flow.ui.components.music.header.MusicSectionHeader
import io.github.aedev.flow.ui.components.shared.DownloadedBadge
import io.github.aedev.flow.ui.components.shared.flowGridColumns
import io.github.aedev.flow.ui.components.shared.pressScale
import io.github.aedev.flow.ui.theme.ArtworkScrimContent
import io.github.aedev.flow.ui.theme.Dimensions
import io.github.aedev.flow.ui.theme.artworkScrim
import io.github.aedev.flow.utils.ThumbnailUrlResolver

private val SpeedDialTileGap = 8.dp
private val SpeedDialPageSpacing = 12.dp
private const val SPEED_DIAL_ROWS = 3
private const val SPEED_DIAL_MAX_TILES = 27
private const val CAPTION_SCRIM_ALPHA = 0.68f
private const val BORDER_ALPHA = 0.22f

/**
 * Original Material 3 Expressive 3×3 paged visual artwork grid for frequent plays (or mood
 * highlights). Uses solid scrim caption strips and neutral outlines with animated pill page
 * indicators beneath the pager.
 */
@Composable
fun SpeedDialSection(
    speedDialTracks: List<MusicTrack>,
    onSongClick: (MusicTrack, List<MusicTrack>, String?) -> Unit,
    modifier: Modifier = Modifier,
    downloadedTrackIds: Set<String> = emptySet(),
    onTrackMenu: (MusicTrack) -> Unit = {},
    onCollectionClick: ((MusicTrack) -> Unit)? = null,
    title: String? = null,
    subtitle: String? = null,
    playFrom: String = "speed_dial",
) {
    if (speedDialTracks.isEmpty()) return

    val distinctTracks =
        remember(speedDialTracks) {
            speedDialTracks
                .filter { it.videoId.isNotBlank() }
                .distinctBy { it.videoId }
                .dedupeCanonicalSongs()
                .take(SPEED_DIAL_MAX_TILES)
        }
    if (distinctTracks.isEmpty()) return

    val playableSongs = remember(distinctTracks) { distinctTracks.filterNot { it.isCollection } }
    val columns = flowGridColumns(compact = 3, medium = 4, expanded = 5)
    val pageSize = columns * SPEED_DIAL_ROWS
    val pages = remember(distinctTracks, pageSize) { distinctTracks.chunked(pageSize) }
    val pagerState = rememberPagerState(pageCount = { pages.size })

    Column(modifier = modifier.fillMaxWidth()) {
        MusicSectionHeader(
            title = title ?: stringResource(R.string.section_speed_dial),
            subtitle = subtitle ?: stringResource(R.string.speed_dial_subtitle),
            action =
                playableSongs.takeIf { it.isNotEmpty() }?.let { songs ->
                    MusicSectionAction.Shuffle {
                        val shuffled = songs.shuffled()
                        onSongClick(shuffled.first(), shuffled, "${playFrom}_shuffle")
                    }
                },
        )
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = Dimensions.ContentPaddingHorizontal),
            pageSpacing = SpeedDialPageSpacing,
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth(),
        ) { pageIndex ->
            val pageRows = pages[pageIndex].chunked(columns)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SpeedDialTileGap),
            ) {
                pageRows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(SpeedDialTileGap),
                    ) {
                        rowItems.forEach { track ->
                            SpeedDialVisualTile(
                                track = track,
                                isDownloaded = downloadedTrackIds.contains(track.videoId),
                                onClick = {
                                    if (track.isCollection && onCollectionClick != null) {
                                        onCollectionClick(track)
                                    } else {
                                        val queue = playableSongs.ifEmpty { listOf(track) }
                                        onSongClick(track, queue, playFrom)
                                    }
                                },
                                onLongClick = { onTrackMenu(track) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (pages.size > 1) {
            SpeedDialPageIndicators(
                pageCount = pages.size,
                currentPage = pagerState.currentPage,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun SpeedDialPageIndicators(
    pageCount: Int,
    currentPage: Int,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            val isSelected = index == currentPage
            val width by animateDpAsState(
                targetValue = if (isSelected) 20.dp else 6.dp,
                label = "speed_dial_page_dot",
            )
            Box(
                modifier =
                    Modifier
                        .width(width)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) scheme.primary else scheme.outlineVariant),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpeedDialVisualTile(
    track: MusicTrack,
    isDownloaded: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isPlaying = isTrackPlaying(track.videoId)
    val scheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val shape = MaterialTheme.shapes.large

    Box(
        modifier =
            modifier
                .aspectRatio(1f)
                .pressScale(interactionSource)
                .clip(shape)
                .background(scheme.surfaceContainerHigh)
                .border(
                    width = 1.dp,
                    color = scheme.outlineVariant.copy(alpha = BORDER_ALPHA),
                    shape = shape,
                ).combinedClickable(
                    interactionSource = interactionSource,
                    indication = ripple(focusRingShape = shape),
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
    ) {
        MusicArtworkImage(
            thumbnailUrl = track.thumbnailUrl,
            mediaId = track.videoId,
            targetSize = ThumbnailUrlResolver.MUSIC_THUMBNAIL_CARD_SIZE,
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (isPlaying) {
            MusicNowPlayingOverlay(
                waveformWidth = 26.dp,
                waveformHeight = 20.dp,
                color = ArtworkScrimContent,
            )
        }
        if (isDownloaded) {
            DownloadedBadge(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
            )
        }
        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(artworkScrim(CAPTION_SCRIM_ALPHA))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.labelMedium,
                color = ArtworkScrimContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
