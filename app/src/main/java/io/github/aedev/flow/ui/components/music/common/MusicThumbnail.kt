/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.components.music.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.ui.components.PlayingWaveform
import io.github.aedev.flow.ui.theme.ArtworkScrimActive
import io.github.aedev.flow.ui.theme.ArtworkScrimContent
import io.github.aedev.flow.ui.theme.ArtworkScrimIndex
import io.github.aedev.flow.ui.theme.Dimensions
import io.github.aedev.flow.utils.ThumbnailUrlResolver

/**
 * Loads music artwork using ordered high-res-first candidates so upgraded `i.ytimg.com` video songs
 * and Google CDN covers degrade gracefully instead of rendering blank on older tracks.
 */
@Composable
fun MusicArtworkImage(
    thumbnailUrl: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    mediaId: String = "",
    targetSize: Int = ThumbnailUrlResolver.MUSIC_THUMBNAIL_CARD_SIZE,
    contentScale: ContentScale = ContentScale.Crop,
    crossfade: Boolean = false,
) {
    val candidates =
        remember(mediaId, thumbnailUrl, targetSize) {
            ThumbnailUrlResolver.resolveMusicThumbnailCandidates(mediaId, thumbnailUrl, targetSize)
        }
    var index by remember(candidates) { mutableIntStateOf(0) }
    val currentUrl = candidates.getOrNull(index)

    if (currentUrl.isNullOrBlank()) {
        Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh))
        return
    }

    val context = LocalPlatformContext.current
    val model =
        remember(currentUrl, crossfade) {
            if (crossfade) {
                ImageRequest
                    .Builder(context)
                    .data(currentUrl)
                    .crossfade(true)
                    .build()
            } else {
                currentUrl
            }
        }

    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = contentScale,
        onError = {
            if (index <= candidates.lastIndex) {
                index++
            }
        },
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
    )
}

/**
 * The single artwork surface for the music library. [shape] covers the circular artist variant,
 * so there is no separate artist thumbnail to keep in sync.
 */
@Composable
fun MusicThumbnail(
    thumbnailUrl: String?,
    modifier: Modifier = Modifier,
    size: Dp = Dimensions.ListThumbnailSize,
    shape: Shape = RoundedCornerShape(Dimensions.ThumbnailCornerRadius),
    mediaId: String = "",
    targetSize: Int = ThumbnailUrlResolver.MUSIC_THUMBNAIL_LIST_SIZE,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    albumIndex: Int? = null,
    thumbnailRatio: Float = 1f,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(size)
                .aspectRatio(thumbnailRatio)
                .clip(shape),
    ) {
        MusicArtworkImage(
            thumbnailUrl = thumbnailUrl,
            mediaId = mediaId,
            targetSize = targetSize,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        if (isPlaying) {
            MusicNowPlayingOverlay()
        } else if (isActive) {
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .background(ArtworkScrimActive),
            )
        }

        if (isSelected) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = stringResource(R.string.ui_selected),
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(size / 2),
                )
            }
        }

        if (albumIndex != null && !isActive && !isPlaying && !isSelected) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(ArtworkScrimIndex),
            ) {
                Text(
                    text = albumIndex.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ArtworkScrimContent,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Two-by-two artwork grid standing in for a collection that has no cover of its own.
 */
@Composable
fun MusicMosaicThumbnail(
    tracks: List<MusicTrack>,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
) {
    Box(modifier = modifier.clip(shape)) {
        Column(modifier = Modifier.fillMaxSize()) {
            repeat(2) { row ->
                Row(modifier = Modifier.weight(1f)) {
                    repeat(2) { col ->
                        val track = tracks.getOrNull(row * 2 + col)
                        MusicArtworkImage(
                            thumbnailUrl = track?.thumbnailUrl,
                            mediaId = track?.videoId.orEmpty(),
                            targetSize = ThumbnailUrlResolver.MUSIC_THUMBNAIL_LIST_SIZE,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}
